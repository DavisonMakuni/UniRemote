package com.purpleblues.uniremote.controller.hisense

import com.purpleblues.uniremote.controller.TvRemoteController
import com.purpleblues.uniremote.controller.samsung.PinningTrustManager
import com.purpleblues.uniremote.data.DeviceRepository
import com.purpleblues.uniremote.data.IpAddressValidator
import com.purpleblues.uniremote.model.CommandResult
import com.purpleblues.uniremote.model.TvConnectionState
import com.purpleblues.uniremote.model.TvDevice
import com.purpleblues.uniremote.model.TvError
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/**
 * Controls a Hisense VIDAA TV through the MQTT service these TVs run on port 36669.
 * (Hisense TVs that run Roku are controlled as Roku TVs.)
 *
 * Some models ask for a 4-digit code shown on the TV the first time. When that happens the app
 * shows a code box ([pairingCodeRequested]). Status only becomes Connected once the TV has
 * accepted the MQTT login.
 *
 * NOT YET TESTED ON A REAL TV.
 */
class HisenseTvController(
    private val repository: DeviceRepository,
    private val scope: CoroutineScope
) : TvRemoteController {

    private val _connectionState =
        MutableStateFlow<TvConnectionState>(TvConnectionState.Disconnected)
    override val connectionState: StateFlow<TvConnectionState> = _connectionState.asStateFlow()

    private val _pairingCodeRequested = MutableStateFlow(false)
    override val pairingCodeRequested: StateFlow<Boolean> = _pairingCodeRequested.asStateFlow()

    private val mutex = Mutex()

    @Volatile private var codeAnswer: CompletableDeferred<String?>? = null
    @Volatile private var session: Session? = null
    @Volatile private var currentDevice: TvDevice? = null
    @Volatile private var userDisconnected = false
    @Volatile private var lastPowerKeyAt = 0L
    @Volatile private var lastFailureDetail: String? = null
    private var reconnectJob: Job? = null

    // PUBLIC API

    override suspend fun connect(device: TvDevice) {
        reconnectJob?.cancel()
        closeSession()

        mutex.withLock {
            userDisconnected = false
            currentDevice = device
            _connectionState.value = TvConnectionState.Connecting

            val error = withContext(Dispatchers.IO) { openSession(device, allowCodePrompt = true) }

            when {
                userDisconnected -> {
                    closeSession()
                    _connectionState.value = TvConnectionState.Disconnected
                }
                error != null -> _connectionState.value = TvConnectionState.Failed(error, lastFailureDetail)
            }
        }
    }

    override suspend fun disconnect() {
        userDisconnected = true
        reconnectJob?.cancel()
        codeAnswer?.complete(null)
        closeSession()
        _connectionState.value = TvConnectionState.Disconnected
    }

    override suspend fun sendKey(key: TvKey): CommandResult {
        val open = session ?: return CommandResult.Failed("Not connected to a TV.")
        val name = HisenseProtocol.keyName(key)
            ?: return CommandResult.Unsupported("This button isn't available on Hisense TVs.")

        if (key == TvKey.Power) lastPowerKeyAt = System.currentTimeMillis()

        val sent = withContext(Dispatchers.IO) {
            open.write(MqttPackets.publish(HisenseProtocol.keyTopic(open.clientId), name.toByteArray()))
        }
        return if (sent) CommandResult.Sent else CommandResult.Failed("The command could not be sent.")
    }

    override suspend fun selectSource(source: TvSource): CommandResult {
        val open = session ?: return CommandResult.Failed("Not connected to a TV.")

        return withContext(Dispatchers.IO) {
            val reply = request(open, "sourcelist", "") { it.topic.contains("sourcelist", ignoreCase = true) }
                ?: return@withContext CommandResult.Unsupported("The TV didn't send its list of inputs.")

            val match = HisenseProtocol.matchSource(
                HisenseProtocol.parseSources(String(reply.payload, Charsets.UTF_8)),
                source
            ) ?: return@withContext CommandResult.Unsupported("This TV has no input called ${source.displayName}.")

            val sent = open.write(
                MqttPackets.publish(
                    HisenseProtocol.uiTopic(open.clientId, "changesource"),
                    HisenseProtocol.changeSourcePayload(match).toByteArray()
                )
            )
            if (sent) CommandResult.Sent else CommandResult.Failed("Lost the connection while changing the input.")
        }
    }

    override suspend fun sendText(text: String): CommandResult =
        CommandResult.Unsupported("Typing from the phone isn't supported on Hisense TVs yet. Use the keyboard on the TV.")

    override fun submitPairingCode(code: String) {
        codeAnswer?.complete(code)
    }

    override fun release() {
        userDisconnected = true
        reconnectJob?.cancel()
        codeAnswer?.complete(null)
        closeSession()
        _connectionState.value = TvConnectionState.Disconnected
    }

    // CONNECTING

    /** One open MQTT connection to the TV. */
    private inner class Session(
        val socket: SSLSocket,
        val input: InputStream,
        val output: OutputStream,
        val clientId: String
    ) {
        private val writeLock = Any()
        val connAck = CompletableDeferred<Int>()
        val messages = MutableSharedFlow<MqttPacket.Publish>(extraBufferCapacity = 64)
        var reader: Job? = null
        var pinger: Job? = null

        fun write(bytes: ByteArray): Boolean = synchronized(writeLock) {
            try {
                output.write(bytes)
                output.flush()
                true
            } catch (e: IOException) {
                false
            }
        }

        fun close() {
            pinger?.cancel()
            reader?.cancel()
            try { socket.close() } catch (e: IOException) { }
        }
    }

    /** Opens the connection and logs in. Returns null on success. */
    private suspend fun openSession(device: TvDevice, allowCodePrompt: Boolean): TvError? {
        lastFailureDetail = null
        if (!IpAddressValidator.isValidIpv4(device.ipAddress)) return TvError.InvalidAddress

        val pinned = repository.getCertificateFingerprint(device.id)
        val trust = PinningTrustManager(pinned)

        val socket = try {
            val context = SSLContext.getInstance("TLS")
            context.init(null, arrayOf(trust), SecureRandom())

            val plain = Socket()
            try {
                plain.connect(InetSocketAddress(device.ipAddress, HisenseProtocol.PORT), CONNECT_TIMEOUT_MS)
            } catch (e: IOException) {
                plain.close()
                throw e
            }
            (context.socketFactory.createSocket(plain, device.ipAddress, HisenseProtocol.PORT, true) as SSLSocket).also {
                it.soTimeout = 0
                it.startHandshake()
            }
        } catch (e: SSLException) {
            lastFailureDetail = "TLS: ${e.javaClass.simpleName}: ${e.message}"
            return if (trust.mismatch) TvError.CertificateChanged else TvError.Unreachable
        } catch (e: IOException) {
            lastFailureDetail = "${e.javaClass.simpleName}: ${e.message}"
            return TvError.Unreachable
        }

        val client = HisenseProtocol.clientId(device.id)
        val open = Session(socket, socket.inputStream, socket.outputStream, client)

        open.reader = scope.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    when (val packet = MqttPackets.read(open.input) ?: break) {
                        is MqttPacket.ConnAck -> open.connAck.complete(packet.returnCode)
                        is MqttPacket.Publish -> {
                            packet.packetId?.let { open.write(MqttPackets.publishAck(it)) }
                            open.messages.tryEmit(packet)
                        }
                        MqttPacket.PingResponse, MqttPacket.Other -> Unit
                    }
                }
            } catch (e: IOException) {
                // The connection ended; handled below
            }
            open.connAck.complete(-1)
            onSessionEnded(open)
        }

        open.write(MqttPackets.connect("uniremote-$client", HisenseProtocol.USERNAME, HisenseProtocol.PASSWORD, KEEP_ALIVE_SECONDS))

        val code = withTimeoutOrNull(LOGIN_TIMEOUT_MS) { open.connAck.await() }
        if (code != 0) {
            open.close()
            lastFailureDetail = "TV login answer: ${code ?: "none"}"
            return when (code) {
                null -> TvError.Timeout
                4, 5 -> TvError.ApprovalDenied
                else -> TvError.Unreachable
            }
        }

        HisenseProtocol.replyTopics(client).forEachIndexed { index, topic ->
            open.write(MqttPackets.subscribe(index + 1, topic))
        }
        open.pinger = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(KEEP_ALIVE_SECONDS * 500L)
                if (!open.write(MqttPackets.pingRequest())) break
            }
        }

        // Newer TVs want a one-time code. Ask the TV for its state to find out.
        val state = request(open, "gettvstate", "") { true }
        if (state != null && HisenseProtocol.needsCode(String(state.payload, Charsets.UTF_8))) {
            if (!allowCodePrompt) {
                open.close()
                return TvError.ApprovalDenied
            }
            val failure = authenticate(open)
            if (failure != null) {
                open.close()
                return failure
            }
        }

        trust.seenFingerprint?.let { seen ->
            if (pinned == null) repository.saveCertificateFingerprint(device.id, seen)
        }
        repository.lastConnectedId = device.id

        session = open
        _connectionState.value = TvConnectionState.Connected
        return null
    }

    /** Asks the user for the code on the TV and sends it. Returns null if the TV accepted it. */
    private suspend fun authenticate(open: Session): TvError? {
        val answer = CompletableDeferred<String?>()
        codeAnswer = answer
        _connectionState.value = TvConnectionState.WaitingForApproval
        _pairingCodeRequested.value = true

        val typed: String? = try {
            withTimeoutOrNull(CODE_TIMEOUT_MS) { answer.await() }
        } finally {
            _pairingCodeRequested.value = false
            codeAnswer = null
        }
        val code = typed ?: return TvError.ApprovalTimeout

        open.write(
            MqttPackets.publish(
                HisenseProtocol.uiTopic(open.clientId, "authenticationcode"),
                HisenseProtocol.authenticationPayload(code).toByteArray()
            )
        )

        // Ask again: if the TV still wants a code, the one typed was wrong.
        delay(AFTER_CODE_DELAY_MS)
        val state = request(open, "gettvstate", "") { true }
        return if (state != null && HisenseProtocol.needsCode(String(state.payload, Charsets.UTF_8))) {
            TvError.PairingCodeWrong
        } else {
            null
        }
    }

    /**
     * Sends a request to the TV's UI service and waits briefly for a matching answer.
     * Returns null if the TV doesn't answer in time.
     */
    private suspend fun request(
        open: Session,
        action: String,
        payload: String,
        accept: (MqttPacket.Publish) -> Boolean
    ): MqttPacket.Publish? = coroutineScope {
        val reply = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeoutOrNull(REPLY_TIMEOUT_MS) { open.messages.first(accept) }
        }
        open.write(MqttPackets.publish(HisenseProtocol.uiTopic(open.clientId, action), payload.toByteArray()))
        reply.await()
    }

    // DROPPED CONNECTIONS

    private fun onSessionEnded(ended: Session) {
        if (session !== ended) return
        session = null
        ended.close()

        val device = currentDevice
        val poweredOffJustNow = System.currentTimeMillis() - lastPowerKeyAt < POWER_GRACE_MS
        if (userDisconnected || device == null || poweredOffJustNow) {
            _connectionState.value = TvConnectionState.Disconnected
            return
        }
        startReconnect(device)
    }

    private fun startReconnect(device: TvDevice) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            var lastError = TvError.Unreachable

            for ((index, waitMs) in RECONNECT_DELAYS_MS.withIndex()) {
                _connectionState.value = TvConnectionState.Reconnecting(index + 1)
                delay(waitMs)

                val error = mutex.withLock {
                    if (userDisconnected) return@launch
                    withContext(Dispatchers.IO) { openSession(device, allowCodePrompt = false) }
                }
                if (error == null) return@launch

                if (userDisconnected) {
                    _connectionState.value = TvConnectionState.Disconnected
                    return@launch
                }
                lastError = error
                if (error == TvError.ApprovalDenied || error == TvError.CertificateChanged) break
            }
            _connectionState.value = TvConnectionState.Failed(lastError, lastFailureDetail)
        }
    }

    private fun closeSession() {
        val open = session
        session = null
        open?.close()
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 5_000
        const val LOGIN_TIMEOUT_MS = 5_000L
        const val REPLY_TIMEOUT_MS = 3_000L
        const val AFTER_CODE_DELAY_MS = 1_500L
        const val CODE_TIMEOUT_MS = 120_000L
        const val KEEP_ALIVE_SECONDS = 60
        const val POWER_GRACE_MS = 10_000L
        val RECONNECT_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L)
    }
}

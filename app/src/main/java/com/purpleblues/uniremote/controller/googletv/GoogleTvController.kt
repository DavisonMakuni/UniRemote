package com.purpleblues.uniremote.controller.googletv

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket

/**
 * Controls a Google TV / Android TV over its "Android TV Remote" service.
 *
 * First time: the TV shows a 6-character code, the user types it in the app, and the TV starts
 * trusting this app's certificate (see [GoogleTvIdentity]). After that the app connects straight
 * away. Status only becomes Connected once the TV has finished its side of the handshake.
 *
 * NOT YET TESTED ON A REAL TV.
 */
class GoogleTvController(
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
    @Volatile private var connection: RemoteConnection? = null
    @Volatile private var currentDevice: TvDevice? = null
    @Volatile private var userDisconnected = false
    @Volatile private var lastPowerKeyAt = 0L
    @Volatile private var lastFailureDetail: String? = null
    private var reconnectJob: Job? = null

    // PUBLIC API

    override suspend fun connect(device: TvDevice) {
        reconnectJob?.cancel()
        closeConnection()

        mutex.withLock {
            userDisconnected = false
            currentDevice = device
            _connectionState.value = TvConnectionState.Connecting

            val error = withContext(Dispatchers.IO) { openWithRepair(device) }

            when {
                userDisconnected -> {
                    closeConnection()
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
        closeConnection()
        _connectionState.value = TvConnectionState.Disconnected
    }

    override suspend fun sendKey(key: TvKey): CommandResult {
        if (key == TvKey.Power) lastPowerKeyAt = System.currentTimeMillis()
        return sendKeyCode(GoogleTvProtocol.keyCode(key))
    }

    override suspend fun selectSource(source: TvSource): CommandResult =
        sendKeyCode(GoogleTvProtocol.sourceKeyCode(source))

    override suspend fun sendText(text: String): CommandResult =
        CommandResult.Unsupported("Typing from the phone isn't supported on Google TV yet. Use the keyboard on the TV.")

    override fun submitPairingCode(code: String) {
        codeAnswer?.complete(code)
    }

    override fun release() {
        userDisconnected = true
        reconnectJob?.cancel()
        codeAnswer?.complete(null)
        closeConnection()
        _connectionState.value = TvConnectionState.Disconnected
    }

    private suspend fun sendKeyCode(code: Int): CommandResult {
        val open = connection ?: return CommandResult.Failed("Not connected to a TV.")
        return withContext(Dispatchers.IO) {
            if (open.write(GoogleTvProtocol.keyInject(code))) {
                CommandResult.Sent
            } else {
                CommandResult.Failed("The command could not be sent.")
            }
        }
    }

    // CONNECTING

    /**
     * Pairs first if this TV has never been paired, then opens the remote connection.
     * If the TV has forgotten this app (a factory reset, for example), it pairs again once.
     */
    private suspend fun openWithRepair(device: TvDevice): TvError? {
        lastFailureDetail = null
        if (!IpAddressValidator.isValidIpv4(device.ipAddress)) return TvError.InvalidAddress

        if (repository.getToken(device.id) == null) {
            pair(device)?.let { return it }
        }

        val first = openRemote(device)
        if (first == TvError.ApprovalDenied) {
            repository.clearToken(device.id)
            pair(device)?.let { return it }
            return openRemote(device)
        }
        return first
    }

    private fun tlsSocket(ip: String, port: Int, trust: PinningTrustManager): SSLSocket {
        val context = SSLContext.getInstance("TLSv1.2")
        context.init(GoogleTvIdentity.keyManagers(), arrayOf(trust), SecureRandom())

        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(ip, port), CONNECT_TIMEOUT_MS)
        } catch (e: IOException) {
            plain.close()
            throw e
        }
        val ssl = context.socketFactory.createSocket(plain, ip, port, true) as SSLSocket
        ssl.soTimeout = HANDSHAKE_TIMEOUT_MS
        ssl.startHandshake()
        return ssl
    }

    // PAIRING

    /** Runs the pairing conversation. Returns null once the TV accepted the code. */
    private suspend fun pair(device: TvDevice): TvError? {
        val socket = try {
            tlsSocket(device.ipAddress, GoogleTvProtocol.PAIRING_PORT, PinningTrustManager(null))
        } catch (e: IOException) {
            lastFailureDetail = "Pairing port: ${e.javaClass.simpleName}: ${e.message}"
            return TvError.Unreachable
        }

        socket.use {
            return try {
                runPairing(device, socket)
            } catch (e: SocketTimeoutException) {
                lastFailureDetail = "The TV stopped answering during pairing"
                TvError.Timeout
            } catch (e: IOException) {
                lastFailureDetail = "Pairing: ${e.javaClass.simpleName}: ${e.message}"
                TvError.Unreachable
            }
        }
    }

    private suspend fun runPairing(device: TvDevice, socket: SSLSocket): TvError? {
        val input = socket.inputStream
        val output = socket.outputStream

        suspend fun exchange(message: ByteArray, expected: PairingStep): Boolean = withContext(Dispatchers.IO) {
            output.write(message)
            output.flush()
            val reply = ProtoWire.readFrame(input)?.let(GoogleTvProtocol::parsePairing)
            reply != null && reply.status == 200 && reply.step == expected
        }

        if (!exchange(GoogleTvProtocol.pairingRequest("UniRemote"), PairingStep.RequestAck)) return TvError.Protocol
        if (!exchange(GoogleTvProtocol.pairingOption(), PairingStep.Option)) return TvError.Protocol
        if (!exchange(GoogleTvProtocol.pairingConfiguration(), PairingStep.ConfigurationAck)) return TvError.Protocol

        // The TV is now showing its code. Wait for the user to type it in the app.
        val code = askForCode() ?: return TvError.ApprovalTimeout

        val serverKey = (socket.session.peerCertificates.firstOrNull() as? X509Certificate)?.publicKey as? RSAPublicKey
            ?: return TvError.Protocol
        val clientKey = GoogleTvIdentity.publicKey()

        val secret = GoogleTvProtocol.pairingSecret(
            clientModulus = clientKey.modulus,
            clientExponent = clientKey.publicExponent,
            serverModulus = serverKey.modulus,
            serverExponent = serverKey.publicExponent,
            code = code
        ) ?: return TvError.PairingCodeWrong

        if (!exchange(GoogleTvProtocol.pairingSecret(secret), PairingStep.SecretAck)) return TvError.PairingCodeWrong

        repository.saveToken(device.id, PAIRED_MARKER)
        return null
    }

    /** Waits for the user to type the code. Null if they gave up, disconnected, or took too long. */
    private suspend fun askForCode(): String? {
        val answer = CompletableDeferred<String?>()
        codeAnswer = answer
        _connectionState.value = TvConnectionState.WaitingForApproval
        _pairingCodeRequested.value = true
        return try {
            withTimeoutOrNull(CODE_TIMEOUT_MS) { answer.await() }
        } finally {
            _pairingCodeRequested.value = false
            codeAnswer = null
        }
    }

    // THE REMOTE CONNECTION

    /** One open remote connection and the coroutine that reads from it. */
    private inner class RemoteConnection(
        val socket: SSLSocket,
        val input: InputStream,
        val output: OutputStream
    ) {
        private val writeLock = Any()
        /** True once the TV finished its handshake, false if the connection ended first. */
        val ready = CompletableDeferred<Boolean>()
        var reader: Job? = null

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
            reader?.cancel()
            try { socket.close() } catch (e: IOException) { }
        }
    }

    /** Opens the remote connection and waits for the TV to finish its handshake. */
    private suspend fun openRemote(device: TvDevice): TvError? {
        val pinned = repository.getCertificateFingerprint(device.id)
        val trust = PinningTrustManager(pinned)

        val socket = try {
            tlsSocket(device.ipAddress, GoogleTvProtocol.REMOTE_PORT, trust)
        } catch (e: SSLException) {
            lastFailureDetail = "TLS: ${e.javaClass.simpleName}: ${e.message}"
            // A certificate we never saw before: refuse. Anything else: the TV doesn't know this app.
            return if (trust.mismatch) TvError.CertificateChanged else TvError.ApprovalDenied
        } catch (e: IOException) {
            lastFailureDetail = "Remote port: ${e.javaClass.simpleName}: ${e.message}"
            return TvError.Unreachable
        }

        socket.soTimeout = 0
        val open = RemoteConnection(socket, socket.inputStream, socket.outputStream)

        open.reader = scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val message = ProtoWire.readFrame(open.input) ?: break
                    when (val event = GoogleTvProtocol.parseRemote(message)) {
                        RemoteEvent.Configure -> open.write(GoogleTvProtocol.remoteConfigure())
                        RemoteEvent.SetActive -> {
                            open.write(GoogleTvProtocol.remoteSetActive())
                            open.ready.complete(true)
                        }
                        is RemoteEvent.Ping -> open.write(GoogleTvProtocol.pingResponse(event.value))
                        RemoteEvent.Error, RemoteEvent.Other -> Unit
                    }
                }
            } catch (e: IOException) {
                // The connection ended; handled below
            }
            open.ready.complete(false)
            onReaderEnded(open)
        }

        val finished = withTimeoutOrNull(READY_TIMEOUT_MS) { open.ready.await() } == true
        if (!finished) {
            open.close()
            lastFailureDetail = "The TV did not finish connecting"
            // It accepted the TLS connection but never talked: it doesn't recognise this app.
            return TvError.ApprovalDenied
        }

        trust.seenFingerprint?.let { seen ->
            if (pinned == null) repository.saveCertificateFingerprint(device.id, seen)
        }
        repository.lastConnectedId = device.id

        connection = open
        _connectionState.value = TvConnectionState.Connected
        return null
    }

    // DROPPED CONNECTIONS

    private fun onReaderEnded(ended: RemoteConnection) {
        if (connection !== ended) return
        connection = null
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
                    withContext(Dispatchers.IO) { openRemote(device) }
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

    private fun closeConnection() {
        val open = connection
        connection = null
        open?.close()
    }

    private companion object {
        const val PAIRED_MARKER = "paired"
        const val CONNECT_TIMEOUT_MS = 5_000
        const val HANDSHAKE_TIMEOUT_MS = 10_000
        const val READY_TIMEOUT_MS = 10_000L
        const val CODE_TIMEOUT_MS = 120_000L
        const val POWER_GRACE_MS = 10_000L
        val RECONNECT_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L)
    }
}

package com.purpleblues.uniremote.controller.lg

import com.purpleblues.uniremote.controller.TvRemoteController
import com.purpleblues.uniremote.controller.samsung.PinningTrustManager
import com.purpleblues.uniremote.controller.samsung.SamsungProtocol
import com.purpleblues.uniremote.data.DeviceRepository
import com.purpleblues.uniremote.data.IpAddressValidator
import com.purpleblues.uniremote.model.CommandResult
import com.purpleblues.uniremote.model.TvConnectionState
import com.purpleblues.uniremote.model.TvDevice
import com.purpleblues.uniremote.model.TvError
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import kotlinx.coroutines.CancellationException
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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext

/**
 * Talks to an LG webOS TV over its local WebSocket interface.
 *
 * It tries the secure port (3001) first and trusts only the TV's own certificate, remembered
 * the first time (same approach as Samsung). Only if that port isn't open at all does it
 * fall back to the plain port (3000) that older TVs use.
 *
 * Connected is only reported after the TV has sent its "registered" message. The first time,
 * the TV shows an "Allow" popup; the key it hands back is saved so later connections are silent.
 *
 * NOT YET TESTED ON A REAL TV.
 */
class LgTvController(
    private val repository: DeviceRepository,
    private val scope: CoroutineScope,
    private val baseClient: OkHttpClient = OkHttpClient()
) : TvRemoteController {

    private val _connectionState =
        MutableStateFlow<TvConnectionState>(TvConnectionState.Disconnected)
    override val connectionState: StateFlow<TvConnectionState> = _connectionState.asStateFlow()

    private val mutex = Mutex()

    @Volatile private var socket: WebSocket? = null
    @Volatile private var pendingSocket: WebSocket? = null
    @Volatile private var pointerSocket: WebSocket? = null
    @Volatile private var currentDevice: TvDevice? = null
    @Volatile private var userDisconnected = false
    @Volatile private var lastPowerKeyAt = 0L
    @Volatile private var lastFailureDetail: String? = null

    /** The client and trust settings of the open connection, reused for the pointer socket. */
    @Volatile private var activeClient: OkHttpClient? = null

    private var reconnectJob: Job? = null

    private val nextRequestId = AtomicInteger(1)
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<LgEvent.Response>>()

    // PUBLIC API

    override suspend fun connect(device: TvDevice) {
        reconnectJob?.cancel()
        dropSockets()

        mutex.withLock {
            userDisconnected = false
            currentDevice = device
            _connectionState.value = TvConnectionState.Connecting

            val error = withContext(Dispatchers.IO) { openBestConnection(device) }

            when {
                userDisconnected -> {
                    dropSockets()
                    _connectionState.value = TvConnectionState.Disconnected
                }
                error != null -> _connectionState.value = TvConnectionState.Failed(error, lastFailureDetail)
            }
        }
    }

    override suspend fun disconnect() {
        userDisconnected = true
        reconnectJob?.cancel()
        dropSockets()
        _connectionState.value = TvConnectionState.Disconnected
    }

    override suspend fun sendKey(key: TvKey): CommandResult {
        if (key == TvKey.Power) lastPowerKeyAt = System.currentTimeMillis()
        return perform(LgProtocol.actionFor(key))
    }

    override suspend fun selectSource(source: TvSource): CommandResult =
        perform(LgProtocol.actionFor(source))

    override suspend fun sendText(text: String): CommandResult {
        if (text.isEmpty()) return CommandResult.Failed("There is no text to send.")
        return perform(LgProtocol.insertText(text))
    }

    override fun release() {
        userDisconnected = true
        reconnectJob?.cancel()
        dropSockets()
        _connectionState.value = TvConnectionState.Disconnected
    }

    // COMMANDS

    private suspend fun perform(action: LgAction): CommandResult {
        if (socket == null) return CommandResult.Failed("Not connected to a TV.")

        return when (action) {
            is LgAction.Request -> sendRequest(action)
            is LgAction.Button -> sendButton(action.name)
            LgAction.ToggleMute -> {
                val status = request("ssap://audio/getStatus", null)
                    ?: return CommandResult.Failed("The TV didn't answer.")
                if (status.error != null) return CommandResult.Failed(status.error)

                sendRequest(
                    LgAction.Request(
                        "ssap://audio/setMute",
                        JSONObject().put("mute", !LgProtocol.isMuted(status.payload))
                    )
                )
            }
        }
    }

    private suspend fun sendRequest(action: LgAction.Request): CommandResult {
        val response = request(action.uri, action.payload)
            ?: return CommandResult.Failed("The TV didn't confirm the command.")
        return if (response.error == null) CommandResult.Sent else CommandResult.Failed(response.error)
    }

    /** Sends a request and waits a few seconds for the TV's answer. Null if there was none. */
    private suspend fun request(uri: String, payload: JSONObject?): LgEvent.Response? {
        val webSocket = socket ?: return null
        val id = "req_${nextRequestId.getAndIncrement()}"
        val answer = CompletableDeferred<LgEvent.Response>()
        pendingRequests[id] = answer

        try {
            if (!webSocket.send(LgProtocol.requestMessage(id, uri, payload))) return null
            return withTimeoutOrNull(REQUEST_TIMEOUT_MS) { answer.await() }
        } finally {
            pendingRequests.remove(id)
        }
    }

    /** Remote buttons (arrows, OK, Back...) travel over a second, lightweight socket the TV opens on request. */
    private suspend fun sendButton(name: String): CommandResult {
        val pointer = pointerSocket ?: openPointerSocket()
            ?: return CommandResult.Failed("The TV didn't open its button channel.")

        if (pointer.send(LgProtocol.buttonMessage(name))) return CommandResult.Sent

        // The channel went away: open a fresh one and try once more
        pointerSocket = null
        val fresh = openPointerSocket()
            ?: return CommandResult.Failed("The TV didn't open its button channel.")
        return if (fresh.send(LgProtocol.buttonMessage(name))) CommandResult.Sent
        else CommandResult.Failed("The command could not be sent.")
    }

    private suspend fun openPointerSocket(): WebSocket? {
        val client = activeClient ?: return null
        val path = request("ssap://com.webos.service.networkinput/getPointerInputSocket", null)
            ?.payload?.optString("socketPath")?.takeIf { it.isNotEmpty() } ?: return null

        val opened = CompletableDeferred<WebSocket?>()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (pointerSocket === webSocket) pointerSocket = null
                opened.complete(null)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (pointerSocket === webSocket) pointerSocket = null
                opened.complete(null)
            }
        }

        val request = try {
            Request.Builder().url(path).build()
        } catch (e: IllegalArgumentException) {
            return null
        }

        val webSocket = client.newWebSocket(request, listener)
        val result = withTimeoutOrNull(REQUEST_TIMEOUT_MS) { opened.await() }
        if (result == null) {
            webSocket.cancel()
            return null
        }
        pointerSocket = result
        return result
    }

    // CONNECTING

    /** Tries the secure port, then the plain one. Returns null on success, or the reason it failed. */
    private suspend fun openBestConnection(device: TvDevice): TvError? {
        lastFailureDetail = null
        if (!IpAddressValidator.isValidIpv4(device.ipAddress)) return TvError.InvalidAddress

        val secureError = openConnection(device, secure = true)
        if (secureError == null) return null

        // Only fall back to the unencrypted port if the secure one wasn't there at all.
        // A refused pairing or a changed certificate must not be "fixed" by dropping security.
        if (secureError != TvError.Unreachable && secureError != TvError.Protocol) return secureError

        return openConnection(device, secure = false)
    }

    private suspend fun openConnection(device: TvDevice, secure: Boolean): TvError? {
        val savedKey = repository.getToken(device.id)
        val pinnedFingerprint = repository.getCertificateFingerprint(device.id)
        val trust = PinningTrustManager(if (secure) pinnedFingerprint else null)

        val request = try {
            Request.Builder().url(LgProtocol.url(device.ipAddress, secure)).build()
        } catch (e: IllegalArgumentException) {
            return TvError.InvalidAddress
        }

        val client = buildClient(device.ipAddress, trust, secure)
        val handshake = CompletableDeferred<TvError?>()

        val listener = object : WebSocketListener() {

            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(LgProtocol.registerMessage(savedKey))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val event = LgProtocol.parseEvent(text)) {
                    is LgEvent.Registered -> {
                        if (handshake.isCompleted) return

                        event.clientKey?.let { key -> if (key != savedKey) repository.saveToken(device.id, key) }
                        if (secure && pinnedFingerprint == null) {
                            trust.seenFingerprint?.let { repository.saveCertificateFingerprint(device.id, it) }
                        }
                        repository.lastConnectedId = device.id

                        pendingSocket = null
                        socket = webSocket
                        activeClient = client
                        _connectionState.value = TvConnectionState.Connected
                        handshake.complete(null)
                    }

                    LgEvent.Prompt -> if (!handshake.isCompleted) {
                        _connectionState.value = TvConnectionState.WaitingForApproval
                    }

                    LgEvent.Denied -> {
                        // A key the TV no longer accepts must not be reused; the next try asks again
                        if (savedKey != null) repository.clearToken(device.id)
                        handshake.complete(TvError.ApprovalDenied)
                    }

                    is LgEvent.Response -> pendingRequests[event.id]?.complete(event)

                    LgEvent.Other -> Unit
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSE, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!handshake.isCompleted) {
                    lastFailureDetail = "TV closed the connection (code $code" +
                        (if (reason.isNotBlank()) ", $reason" else "") + ")"
                    handshake.complete(TvError.Unreachable)
                } else {
                    handleDropped(webSocket)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!handshake.isCompleted) {
                    lastFailureDetail = (if (secure) "secure port: " else "plain port: ") +
                        t.javaClass.simpleName + ": " + (t.message ?: "no message")
                    handshake.complete(SamsungProtocol.errorFor(t, trust.mismatch))
                } else {
                    handleDropped(webSocket)
                }
            }
        }

        val webSocket = client.newWebSocket(request, listener)
        pendingSocket = webSocket

        val finished = try {
            withTimeoutOrNull(APPROVAL_TIMEOUT_MS) { handshake.await(); true } ?: false
        } catch (e: CancellationException) {
            webSocket.cancel()
            pendingSocket = null
            throw e
        }

        if (!finished) {
            webSocket.cancel()
            pendingSocket = null
            lastFailureDetail = "No reply for ${APPROVAL_TIMEOUT_MS / 1000} s after connecting"
            return TvError.ApprovalTimeout
        }

        val error = handshake.await()
        if (error != null) {
            webSocket.cancel()
            pendingSocket = null
        }
        return error
    }

    /** For the secure port, trusts only this TV's own certificate and only for this TV's address. */
    private fun buildClient(ipAddress: String, trust: PinningTrustManager, secure: Boolean): OkHttpClient {
        val builder = baseClient.newBuilder()
            .connectTimeout(TCP_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)

        if (secure) {
            val sslContext = SSLContext.getInstance("TLS")
            sslContext.init(null, arrayOf(trust), SecureRandom())
            builder.sslSocketFactory(sslContext.socketFactory, trust)
                .hostnameVerifier(HostnameVerifier { host, _ -> host == ipAddress })
        }
        return builder.build()
    }

    // DROPPED CONNECTIONS AND RECONNECTING

    private fun handleDropped(webSocket: WebSocket) {
        if (webSocket !== socket) return
        socket = null
        pointerSocket?.cancel()
        pointerSocket = null
        failPendingRequests()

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
                    withContext(Dispatchers.IO) { openBestConnection(device) }
                }

                if (error == null) return@launch

                if (userDisconnected) {
                    _connectionState.value = TvConnectionState.Disconnected
                    return@launch
                }

                lastError = error
                if (error in FATAL_ERRORS) break
            }

            _connectionState.value = TvConnectionState.Failed(lastError, lastFailureDetail)
        }
    }

    private fun failPendingRequests() {
        // Wake up anything waiting for an answer that will never come
        pendingRequests.values.forEach {
            it.complete(LgEvent.Response("", JSONObject(), "Lost the connection to the TV."))
        }
        pendingRequests.clear()
    }

    private fun dropSockets() {
        val open = socket
        socket = null
        open?.cancel()

        pointerSocket?.cancel()
        pointerSocket = null

        pendingSocket?.cancel()
        pendingSocket = null

        failPendingRequests()
    }

    private companion object {
        const val NORMAL_CLOSE = 1000
        const val TCP_CONNECT_TIMEOUT_SECONDS = 5L
        const val PING_INTERVAL_SECONDS = 20L
        const val APPROVAL_TIMEOUT_MS = 40_000L
        const val REQUEST_TIMEOUT_MS = 4_000L
        const val POWER_GRACE_MS = 10_000L
        val RECONNECT_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L)

        val FATAL_ERRORS = setOf(
            TvError.InvalidAddress,
            TvError.LocalNetworkDenied,
            TvError.ApprovalDenied,
            TvError.CertificateChanged
        )
    }
}

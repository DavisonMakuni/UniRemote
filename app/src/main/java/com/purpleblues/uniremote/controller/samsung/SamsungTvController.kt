package com.purpleblues.uniremote.controller.samsung

import com.purpleblues.uniremote.controller.TvRemoteController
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
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext

/**
 * Talks to a Samsung (Tizen) TV over its local WebSocket remote-control interface.
 *
 * Connection status is only ever set to Connected after the TV itself has sent
 * its "channel connect" message. If the connection drops, the controller tries
 * to reconnect a few times and reports every step honestly.
 *
 * NOT YET TESTED ON A REAL TV. See the testing plan.
 */
class SamsungTvController(
    private val repository: DeviceRepository,
    private val scope: CoroutineScope,
    private val baseClient: OkHttpClient = OkHttpClient()
) : TvRemoteController {

    private val _connectionState =
        MutableStateFlow<TvConnectionState>(TvConnectionState.Disconnected)
    override val connectionState: StateFlow<TvConnectionState> = _connectionState.asStateFlow()

    /** Only one connection attempt runs at a time. */
    private val mutex = Mutex()

    /** The open, approved connection. Null unless we are really connected. */
    @Volatile
    private var socket: WebSocket? = null

    /** A connection that is still being set up. */
    @Volatile
    private var pendingSocket: WebSocket? = null

    @Volatile
    private var currentDevice: TvDevice? = null

    /** True once the user asked to disconnect, so we must not reconnect. */
    @Volatile
    private var userDisconnected = false

    /** When we last sent the power key, so a TV switching off isn't treated as an error. */
    @Volatile
    private var lastPowerKeyAt = 0L

    private var reconnectJob: Job? = null

    // PUBLIC API

    override suspend fun connect(device: TvDevice) {
        reconnectJob?.cancel()
        dropSockets()

        mutex.withLock {
            userDisconnected = false
            currentDevice = device
            _connectionState.value = TvConnectionState.Connecting

            val error = withContext(Dispatchers.IO) { openWithTokenRetry(device) }

            when {
                userDisconnected -> {
                    dropSockets()
                    _connectionState.value = TvConnectionState.Disconnected
                }
                error != null -> _connectionState.value = TvConnectionState.Failed(error, lastFailureDetail)
                // On success the listener has already set Connected.
            }
        }
    }

    override suspend fun disconnect() {
        userDisconnected = true
        reconnectJob?.cancel()
        socket?.close(NORMAL_CLOSE, "Disconnected by user")
        socket = null
        pendingSocket?.cancel()
        pendingSocket = null
        _connectionState.value = TvConnectionState.Disconnected
    }

    override suspend fun sendKey(key: TvKey): CommandResult {
        val webSocket = socket ?: return CommandResult.Failed("Not connected to a TV.")

        if (key == TvKey.Power) lastPowerKeyAt = System.currentTimeMillis()

        val sent = webSocket.send(SamsungProtocol.keyMessage(SamsungProtocol.keyCode(key)))
        return if (sent) CommandResult.Sent else CommandResult.Failed("The command could not be sent.")
    }

    override suspend fun selectSource(source: TvSource): CommandResult {
        val webSocket = socket ?: return CommandResult.Failed("Not connected to a TV.")

        for ((index, code) in SamsungProtocol.sourceKeys(source).withIndex()) {
            // The TV needs a moment to show the Source menu before it accepts arrow keys
            if (index == 1) delay(MENU_OPEN_DELAY_MS) else if (index > 1) delay(KEY_STEP_DELAY_MS)

            if (!webSocket.send(SamsungProtocol.keyMessage(code))) {
                return CommandResult.Failed("Lost the connection while changing the input.")
            }
        }
        return CommandResult.Sent
    }

    override suspend fun sendText(text: String): CommandResult {
        val webSocket = socket ?: return CommandResult.Failed("Not connected to a TV.")
        if (text.isEmpty()) return CommandResult.Failed("There is no text to send.")

        val sent = webSocket.send(SamsungProtocol.textMessage(text))
        return if (sent) CommandResult.Sent else CommandResult.Failed("The text could not be sent.")
    }

    override fun release() {
        userDisconnected = true
        reconnectJob?.cancel()
        dropSockets()
        _connectionState.value = TvConnectionState.Disconnected
    }

    // CONNECTING

    /**
     * Opens the WebSocket and waits for the TV's answer.
     * Returns null on success, or the reason it failed.
     */
    @Volatile
    private var lastFailureDetail: String? = null

    /** Set when the TV refused the pairing token we had saved (for example after a TV reset). */
    @Volatile
    private var savedTokenRejected = false

    /**
     * Opens a connection. If the TV no longer accepts our saved pairing token, the token is
     * thrown away and we try once more without it, which makes the TV show its Allow popup
     * again. Before, this case ended in "rejected" and the user had to remove and re-add the TV.
     */
    private suspend fun openWithTokenRetry(device: TvDevice): TvError? {
        val first = openConnection(device)
        if (first == TvError.ApprovalDenied && savedTokenRejected) {
            return openConnection(device)
        }
        return first
    }

    private suspend fun openConnection(device: TvDevice): TvError? {
        lastFailureDetail = null
        savedTokenRejected = false
        if (!IpAddressValidator.isValidIpv4(device.ipAddress)) return TvError.InvalidAddress

        val token = repository.getToken(device.id)
        val hadSavedToken = token != null
        val pinnedFingerprint = repository.getCertificateFingerprint(device.id)
        val trust = PinningTrustManager(pinnedFingerprint)

        val request = try {
            Request.Builder().url(SamsungProtocol.buildUrl(device.ipAddress, token)).build()
        } catch (e: IllegalArgumentException) {
            return TvError.InvalidAddress
        }

        val handshake = CompletableDeferred<TvError?>()

        val listener = object : WebSocketListener() {

            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (token == null) {
                    // Without a saved token the TV is about to show an Allow/Deny popup.
                    if (!handshake.isCompleted) {
                        _connectionState.value = TvConnectionState.WaitingForApproval
                    }
                } else {
                    // A saved token normally connects at once. If the TV is still silent after
                    // a moment, it is probably asking for permission again, so say so.
                    scope.launch {
                        delay(APPROVAL_HINT_DELAY_MS)
                        if (!handshake.isCompleted) {
                            _connectionState.value = TvConnectionState.WaitingForApproval
                        }
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val event = SamsungProtocol.parseEvent(text)) {
                    is SamsungEvent.Connected -> {
                        if (handshake.isCompleted) return

                        event.token?.let { newToken ->
                            if (newToken != token) repository.saveToken(device.id, newToken)
                        }
                        trust.seenFingerprint?.let { seen ->
                            if (pinnedFingerprint == null) {
                                repository.saveCertificateFingerprint(device.id, seen)
                            }
                        }
                        repository.lastConnectedId = device.id

                        pendingSocket = null
                        socket = webSocket
                        _connectionState.value = TvConnectionState.Connected
                        handshake.complete(null)
                    }

                    SamsungEvent.Unauthorized -> {
                        // A saved token the TV no longer accepts must not be reused.
                        if (token != null) {
                            repository.clearToken(device.id)
                            savedTokenRejected = true
                        }
                        handshake.complete(TvError.ApprovalDenied)
                    }

                    SamsungEvent.TimedOut -> handshake.complete(TvError.ApprovalTimeout)

                    SamsungEvent.Other -> Unit
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(NORMAL_CLOSE, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!handshake.isCompleted) {
                    lastFailureDetail = "TV closed the connection (code $code" +
                        (if (reason.isNotBlank()) ", $reason" else "") +
                        "), saved pairing used: $hadSavedToken"
                    handshake.complete(TvError.Unreachable)
                } else {
                    handleDropped(webSocket)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!handshake.isCompleted) {
                    lastFailureDetail = t.javaClass.simpleName + ": " + (t.message ?: "no message") +
                        (response?.let { ", HTTP ${it.code}" } ?: "") +
                        ", saved pairing used: $hadSavedToken"
                    handshake.complete(SamsungProtocol.errorFor(t, trust.mismatch))
                } else {
                    handleDropped(webSocket)
                }
            }
        }

        val webSocket = buildClient(device.ipAddress, trust).newWebSocket(request, listener)
        pendingSocket = webSocket

        // The TV's popup times out after about 30 seconds, so allow a little longer.
        // This applies to saved TVs too, because many TVs ask for permission on every connection.
        val timeoutMs = APPROVAL_TIMEOUT_MS

        val finished = try {
            withTimeoutOrNull(timeoutMs) {
                handshake.await()
                true
            } ?: false
        } catch (e: CancellationException) {
            webSocket.cancel()
            pendingSocket = null
            throw e
        }

        if (!finished) {
            webSocket.cancel()
            pendingSocket = null
            lastFailureDetail = "No reply for ${timeoutMs / 1000} s after connecting, saved pairing used: $hadSavedToken"
            return TvError.ApprovalTimeout
        }

        val error = handshake.await()
        if (error != null) {
            webSocket.cancel()
            pendingSocket = null
        }
        return error
    }

    /** An HTTP client that trusts only this TV's own certificate, and only for this TV's address. */
    private fun buildClient(ipAddress: String, trust: PinningTrustManager): OkHttpClient {
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(trust), SecureRandom())

        return baseClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trust)
            .hostnameVerifier(HostnameVerifier { host, _ -> host == ipAddress })
            .connectTimeout(TCP_CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            // Pings let us notice when the TV disappears without saying goodbye.
            .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
            .build()
    }

    // DROPPED CONNECTIONS AND RECONNECTING

    private fun handleDropped(webSocket: WebSocket) {
        // Ignore events from sockets we already replaced or closed on purpose.
        if (webSocket !== socket) return
        socket = null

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
                    withContext(Dispatchers.IO) { openWithTokenRetry(device) }
                }

                if (error == null) return@launch // Connected again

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

    private fun dropSockets() {
        val open = socket
        socket = null
        open?.cancel()

        val pending = pendingSocket
        pendingSocket = null
        pending?.cancel()
    }

    private companion object {
        const val NORMAL_CLOSE = 1000
        const val TCP_CONNECT_TIMEOUT_SECONDS = 5L
        const val PING_INTERVAL_SECONDS = 20L
        const val APPROVAL_HINT_DELAY_MS = 2_000L
        const val APPROVAL_TIMEOUT_MS = 40_000L
        const val POWER_GRACE_MS = 10_000L

        /** Wait after opening the Source menu, and between the keys that follow. */
        const val MENU_OPEN_DELAY_MS = 1_200L
        const val KEY_STEP_DELAY_MS = 250L

        /** Waits before each reconnect attempt. */
        val RECONNECT_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L)

        /** Errors where trying again automatically would not help. */
        val FATAL_ERRORS = setOf(
            TvError.InvalidAddress,
            TvError.LocalNetworkDenied,
            TvError.ApprovalDenied,
            TvError.CertificateChanged
        )
    }
}

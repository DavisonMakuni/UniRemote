package com.purpleblues.uniremote.controller.roku

import com.purpleblues.uniremote.controller.TvRemoteController
import com.purpleblues.uniremote.data.DeviceRepository
import com.purpleblues.uniremote.data.IpAddressValidator
import com.purpleblues.uniremote.model.CommandResult
import com.purpleblues.uniremote.model.TvConnectionState
import com.purpleblues.uniremote.model.TvDevice
import com.purpleblues.uniremote.model.TvError
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * Controls a Roku TV (TCL, Hisense Roku models and others) over Roku's HTTP interface.
 *
 * Roku has no real connection, so "Connected" means the TV answered its device-info page
 * just now. While connected, the TV is asked again every few seconds; if it stops answering
 * the controller reconnects a few times and then reports Failed. No pairing is needed.
 *
 * NOT YET TESTED ON A REAL TV.
 */
class RokuTvController(
    private val repository: DeviceRepository,
    private val scope: CoroutineScope,
    baseClient: OkHttpClient = OkHttpClient()
) : TvRemoteController {

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .build()

    private val _connectionState =
        MutableStateFlow<TvConnectionState>(TvConnectionState.Disconnected)
    override val connectionState: StateFlow<TvConnectionState> = _connectionState.asStateFlow()

    private val mutex = Mutex()

    @Volatile
    private var currentDevice: TvDevice? = null

    @Volatile
    private var userDisconnected = false

    /** When the app last sent Power: a TV going to standby may stop answering, which isn't an error. */
    @Volatile
    private var lastPowerKeyAt = 0L

    private var monitorJob: Job? = null

    override suspend fun connect(device: TvDevice) {
        monitorJob?.cancel()

        mutex.withLock {
            userDisconnected = false
            currentDevice = device
            _connectionState.value = TvConnectionState.Connecting

            val error = withContext(Dispatchers.IO) { probe(device) }

            when {
                userDisconnected -> _connectionState.value = TvConnectionState.Disconnected
                error != null -> _connectionState.value = TvConnectionState.Failed(error.first, error.second)
                else -> {
                    repository.lastConnectedId = device.id
                    _connectionState.value = TvConnectionState.Connected
                    startMonitoring(device)
                }
            }
        }
    }

    override suspend fun disconnect() {
        userDisconnected = true
        monitorJob?.cancel()
        _connectionState.value = TvConnectionState.Disconnected
    }

    override suspend fun sendKey(key: TvKey): CommandResult {
        val device = currentDevice
        if (_connectionState.value !is TvConnectionState.Connected || device == null) {
            return CommandResult.Failed("Not connected to a TV.")
        }

        val rokuKey = RokuProtocol.keyName(key)
            ?: return CommandResult.Unsupported("Roku TVs don't have a ${key.name} button.")

        if (key == TvKey.Power) lastPowerKeyAt = System.currentTimeMillis()
        return withContext(Dispatchers.IO) { press(device, rokuKey) }
    }

    override suspend fun selectSource(source: TvSource): CommandResult {
        val device = currentDevice
        if (_connectionState.value !is TvConnectionState.Connected || device == null) {
            return CommandResult.Failed("Not connected to a TV.")
        }
        return withContext(Dispatchers.IO) { press(device, RokuProtocol.sourceKey(source)) }
    }

    override suspend fun sendText(text: String): CommandResult {
        val device = currentDevice
        if (_connectionState.value !is TvConnectionState.Connected || device == null) {
            return CommandResult.Failed("Not connected to a TV.")
        }
        if (text.isEmpty()) return CommandResult.Failed("There is no text to send.")

        for (character in text) {
            val result = withContext(Dispatchers.IO) { press(device, RokuProtocol.literalKey(character)) }
            if (result !is CommandResult.Sent) return result
            delay(CHARACTER_GAP_MS)
        }
        return CommandResult.Sent
    }

    override fun release() {
        userDisconnected = true
        monitorJob?.cancel()
        _connectionState.value = TvConnectionState.Disconnected
    }

    // HTTP

    /** Presses one key. The TV answers 200 when it took the key. */
    private fun press(device: TvDevice, rokuKey: String): CommandResult {
        val request = Request.Builder()
            .url(RokuProtocol.keyUrl(device.ipAddress, rokuKey))
            .post(ByteArray(0).toRequestBody())
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> CommandResult.Sent
                    response.code == 403 -> CommandResult.Failed(TvError.ControlDisabled.message)
                    else -> CommandResult.Failed("The TV answered with an error (HTTP ${response.code}).")
                }
            }
        } catch (e: IOException) {
            CommandResult.Failed("The command could not be sent.")
        }
    }

    /** Asks the TV for its device-info page. Returns null if it answered, otherwise the reason and detail. */
    private fun probe(device: TvDevice): Pair<TvError, String?>? {
        if (!IpAddressValidator.isValidIpv4(device.ipAddress)) return TvError.InvalidAddress to null

        val request = try {
            Request.Builder().url(RokuProtocol.deviceInfoUrl(device.ipAddress)).get().build()
        } catch (e: IllegalArgumentException) {
            return TvError.InvalidAddress to null
        }

        return try {
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> null
                    response.code == 403 -> TvError.ControlDisabled to "HTTP 403"
                    else -> TvError.Protocol to "HTTP ${response.code}"
                }
            }
        } catch (e: SocketTimeoutException) {
            TvError.Timeout to e.javaClass.simpleName
        } catch (e: SecurityException) {
            TvError.LocalNetworkDenied to null
        } catch (e: IOException) {
            val denied = e.message.orEmpty().let { it.contains("EPERM") || it.contains("Operation not permitted", true) }
            (if (denied) TvError.LocalNetworkDenied else TvError.Unreachable) to
                (e.javaClass.simpleName + ": " + (e.message ?: "no message"))
        }
    }

    // WATCHING THE CONNECTION

    private fun startMonitoring(device: TvDevice) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            var misses = 0

            while (isActive) {
                delay(CHECK_INTERVAL_MS)

                val answer = withContext(Dispatchers.IO) { probe(device) }
                if (answer == null) {
                    misses = 0
                    continue
                }

                if (++misses < MISSES_BEFORE_DROP) continue

                val poweredOffJustNow = System.currentTimeMillis() - lastPowerKeyAt < POWER_GRACE_MS
                if (poweredOffJustNow) {
                    _connectionState.value = TvConnectionState.Disconnected
                } else {
                    reconnect(device)
                }
                return@launch
            }
        }
    }

    private suspend fun reconnect(device: TvDevice) {
        var last: Pair<TvError, String?> = TvError.Unreachable to null

        for ((index, waitMs) in RECONNECT_DELAYS_MS.withIndex()) {
            _connectionState.value = TvConnectionState.Reconnecting(index + 1)
            delay(waitMs)
            if (userDisconnected) return

            val error = withContext(Dispatchers.IO) { probe(device) }
            if (error == null) {
                _connectionState.value = TvConnectionState.Connected
                startMonitoring(device)
                return
            }
            last = error
            if (error.first == TvError.InvalidAddress || error.first == TvError.LocalNetworkDenied) break
        }

        _connectionState.value = TvConnectionState.Failed(last.first, last.second)
    }

    private companion object {
        const val CHECK_INTERVAL_MS = 8_000L
        const val MISSES_BEFORE_DROP = 2
        const val POWER_GRACE_MS = 10_000L
        const val CHARACTER_GAP_MS = 60L
        val RECONNECT_DELAYS_MS = listOf(2_000L, 4_000L, 8_000L)
    }
}

package com.purpleblues.uniremote.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.purpleblues.uniremote.controller.TvRemoteController
import com.purpleblues.uniremote.controller.lg.LgTvController
import com.purpleblues.uniremote.controller.googletv.GoogleTvController
import com.purpleblues.uniremote.controller.hisense.HisenseTvController
import com.purpleblues.uniremote.controller.roku.RokuTvController
import com.purpleblues.uniremote.controller.samsung.SamsungTvController
import com.purpleblues.uniremote.data.DeviceRepository
import com.purpleblues.uniremote.data.DiscoveredTv
import com.purpleblues.uniremote.data.IpAddressValidator
import com.purpleblues.uniremote.data.Relocation
import com.purpleblues.uniremote.data.TvDiscovery
import com.purpleblues.uniremote.model.CommandResult
import com.purpleblues.uniremote.model.ConfirmationModalData
import com.purpleblues.uniremote.model.TvBrand
import com.purpleblues.uniremote.model.TvConnectionState
import com.purpleblues.uniremote.model.TvDevice
import com.purpleblues.uniremote.model.TvError
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import com.purpleblues.uniremote.ui.StatusKind
import com.purpleblues.uniremote.ui.TvDeviceUi
import com.purpleblues.uniremote.ui.UniRemoteUiState
import com.purpleblues.uniremote.ui.UserPrefs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sits between the screens and the TV code. The screens only read its state
 * and call its functions; all connecting and command sending happens here.
 */
class UniRemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DeviceRepository(application)

    /** One controller per brand, created the first time a TV of that brand is used. */
    private val controllers = HashMap<TvBrand, TvRemoteController>()

    private val _controller = MutableStateFlow(controllerFor(TvBrand.Samsung))

    /** The controller of the TV that is active now. It changes when a TV of another brand is used. */
    private val controller: TvRemoteController get() = _controller.value

    /** All saved TVs. */
    val devices: StateFlow<List<TvDevice>> = repository.devices

    /** The real connection status of the active TV. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val connectionState: StateFlow<TvConnectionState> =
        _controller
            .flatMapLatest { it.connectionState }
            .stateIn(viewModelScope, SharingStarted.Eagerly, TvConnectionState.Disconnected)

    /** True while the active TV is showing a pairing code that the user must type in. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pairingCodeRequested: StateFlow<Boolean> =
        _controller
            .flatMapLatest { it.pairingCodeRequested }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _activeDeviceId = MutableStateFlow<String?>(null)

    /** The TV we are connecting to, connected to, or just lost. Null if none yet. */
    val activeDeviceId: StateFlow<String?> = _activeDeviceId.asStateFlow()

    /** The TV shown on the main screens: the active one, else the last used, else the first saved. */
    val primaryDevice: StateFlow<TvDevice?> =
        combine(devices, _activeDeviceId) { saved, activeId -> pickPrimary(saved, activeId) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, pickPrimary(devices.value, null))

    // Wi-Fi status (real, from the system)

    private val connectivityManager =
        application.getSystemService(ConnectivityManager::class.java)

    private val _wifiAvailable = MutableStateFlow(isOnWifi())

    /** True while the phone's current network is Wi-Fi. */
    val wifiAvailable: StateFlow<Boolean> = _wifiAvailable.asStateFlow()

    /**
     * Watches the Wi-Fi network itself, not Android's "default" network. The default network can
     * briefly switch to mobile data (for example while a scan runs on a Wi-Fi with no internet),
     * and the app used to show "Wi-Fi off" then even though Wi-Fi stayed connected.
     */
    private val wifiNetworks = java.util.concurrent.ConcurrentHashMap.newKeySet<Network>()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            wifiNetworks.add(network)
            _wifiAvailable.value = true
        }

        override fun onLost(network: Network) {
            wifiNetworks.remove(network)
            _wifiAvailable.value = wifiNetworks.isNotEmpty()
        }
    }

    // Short messages for the screen to show in the pop-up pill (errors and results)

    private val _banner = MutableStateFlow<String?>(null)
    private var bannerJob: Job? = null

    private val _currentSource = MutableStateFlow<TvSource?>(null)

    /** The last input chosen in this app. The TV doesn't report its input, so this can be out of date. */
    val currentSource: StateFlow<TvSource?> = _currentSource.asStateFlow()

    private var connectJob: Job? = null

    /** Looking up which brand a typed IP address belongs to, before pairing starts. */
    private var pairJob: Job? = null

    private var sourceJob: Job? = null

    private val discovery = TvDiscovery(application)

    private val _discoveryState = MutableStateFlow(DiscoveryState())

    /** TVs found on the Wi-Fi network while the Add Device screen is open. */
    val discoveryState: StateFlow<DiscoveryState> = _discoveryState.asStateFlow()

    private var discoveryJob: Job? = null

    /** Lets a cancelled scan know it has been replaced, so it doesn't overwrite the new one. */
    private var scanGeneration = 0

    /** A TV added only for this pairing attempt. It is removed again if pairing fails. */
    private var unpairedNewDeviceId: String? = null

    /** False after the user taps Disconnect, so the app doesn't reconnect behind their back. */
    private var autoReconnect = true

    /** True after the app sent the Power key, so the next Power press tries to wake the TV. */
    private var turnedOffByApp = false


    // SCREEN STATE (what the screens read)

    private val uiPrefsFile = application.getSharedPreferences("uniremote_ui", Context.MODE_PRIVATE)

    private val _prefs = MutableStateFlow(
        UserPrefs(
            hapticFeedbackEnabled = uiPrefsFile.getBoolean("haptic", true),
            buttonSoundsEnabled = uiPrefsFile.getBoolean("sounds", false)
        )
    )

    private data class ScreenExtras(
        val keyboardText: String = "",
        val pendingSource: TvSource? = null,
        val detailDeviceId: String? = null,
        val discoveryBrand: TvBrand? = null,
        val isPairing: Boolean = false,
        val isPlaying: Boolean = true,
        val modal: ConfirmationModalData? = null
    )

    private val extras = MutableStateFlow(ScreenExtras())

    private data class Core(
        val devices: List<TvDeviceUi>,
        val selectedId: String?,
        val wifi: Boolean,
        val discovery: DiscoveryState,
        val prefs: UserPrefs
    )

    private val deviceUi: Flow<List<TvDeviceUi>> =
        combine(devices, _activeDeviceId, connectionState) { saved, activeId, state ->
            saved.map { it.toUi(activeId, state) }
        }

    private val core: Flow<Core> =
        combine(deviceUi, primaryDevice, wifiAvailable, discoveryState, _prefs) { list, primary, wifi, found, prefs ->
            Core(list, primary?.id, wifi, found, prefs)
        }

    private val connectionInfo: Flow<Pair<TvConnectionState, Boolean>> =
        combine(connectionState, pairingCodeRequested) { state, codeAsked -> state to codeAsked }

    /** One object with everything the screens need. */
    val uiState: StateFlow<UniRemoteUiState> =
        combine(core, extras, currentSource, connectionInfo, _banner) { c, t, source, info, banner ->
            val (state, codeAsked) = info
            val selected = c.devices.firstOrNull { it.id == c.selectedId }
            UniRemoteUiState(
                devices = c.devices,
                selectedDevice = selected,
                detailDevice = c.devices.firstOrNull { it.id == t.detailDeviceId } ?: selected,
                wifiAvailable = c.wifi,
                preferences = c.prefs,
                discovery = c.discovery,
                discoveryBrand = t.discoveryBrand,
                isPairing = t.isPairing,
                pairingCodeRequested = codeAsked,
                pairingStatus = when {
                    codeAsked -> "Type the code shown on your TV."
                    !t.isPairing -> null
                    state is TvConnectionState.WaitingForApproval -> "Choose Allow on your TV to finish pairing."
                    state is TvConnectionState.Connecting -> "Connecting to your TV..."
                    else -> null
                },
                keyboardText = t.keyboardText,
                pendingSource = t.pendingSource ?: source,
                currentSource = source,
                isPlaying = t.isPlaying,
                banner = banner,
                confirmationModal = t.modal
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, UniRemoteUiState())

    private fun TvDevice.toUi(activeId: String?, state: TvConnectionState): TvDeviceUi {
        val (label, kind) = if (id != activeId) {
            "Not connected" to StatusKind.Neutral
        } else when (state) {
            TvConnectionState.Disconnected -> "Disconnected" to StatusKind.Neutral
            TvConnectionState.Connecting -> "Connecting..." to StatusKind.Busy
            TvConnectionState.WaitingForApproval -> "Waiting for TV approval" to StatusKind.Warning
            TvConnectionState.Connected -> "Connected" to StatusKind.Positive
            is TvConnectionState.Reconnecting -> "Reconnecting (${state.attempt}/3)..." to StatusKind.Warning
            is TvConnectionState.Failed -> "Connection failed" to StatusKind.Error
        }
        return TvDeviceUi(
            id = id,
            name = name,
            brand = brand,
            room = room,
            ipAddress = ipAddress,
            isConnected = id == activeId && state is TvConnectionState.Connected,
            statusLabel = label,
            statusKind = kind
        )
    }

    init {
        connectivityManager.registerNetworkCallback(
            android.net.NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build(),
            networkCallback
        )

        // Tell the user when automatic reconnecting has given up
        viewModelScope.launch {
            var previous: TvConnectionState = TvConnectionState.Disconnected
            connectionState.collect { state ->
                if (state is TvConnectionState.Failed && previous is TvConnectionState.Reconnecting) {
                    say("Lost the connection to the TV. ${state.error.message}" + (state.detail?.let { " ($it)" } ?: ""))
                }
                previous = state
            }
        }
    }

    // CONNECTING

    /**
     * Adds a TV by IP address and pairs with it. If pairing fails and the TV
     * was new, it is not kept. [onResult] is told whether it worked.
     */
    fun pairNewDevice(ipInput: String, room: String, onResult: (Boolean) -> Unit) {
        val ip = ipInput.trim()

        if (!IpAddressValidator.isValidIpv4(ip)) {
            extras.update { it.copy(modal = ConfirmationModalData("Invalid IP Address", TvError.InvalidAddress.message)) }
            onResult(false)
            return
        }

        extras.update { it.copy(isPairing = true) }
        pairJob?.cancel()
        pairJob = viewModelScope.launch {
            // Find out which brand answers at that address. If none is recognised, try Samsung,
            // as the app always did, so the error message still says what went wrong.
            val identified = discovery.identify(ip)
            pair(identified ?: DiscoveredTv(ip, TvBrand.Samsung, "Samsung TV"), room, onResult)
        }
    }

    /** Pairs with a TV that was found by [startDiscovery]. */
    fun pairDiscovered(tv: DiscoveredTv, room: String, onResult: (Boolean) -> Unit) {
        pair(tv, room, onResult)
    }

    private fun pair(tv: DiscoveredTv, room: String, onResult: (Boolean) -> Unit) {
        val brand = tv.brand
        if (!brand.supported) {
            extras.update { it.copy(isPairing = false) }
            say("${brand.displayName} TVs aren't supported yet.")
            onResult(false)
            return
        }

        stopDiscovery()
        extras.update { it.copy(isPairing = true) }

        val existedBefore = devices.value.any { it.brand == brand && it.ipAddress == tv.ipAddress }
        val device = repository.addDevice(
            name = tv.name,
            ipAddress = tv.ipAddress,
            brand = brand,
            macAddress = tv.mac,
            uid = tv.uid
        )

        val cleanRoom = room.trim().ifEmpty { "Living Room" }
        startConnect(device, removeIfFailed = !existedBefore) { connected ->
            extras.update { it.copy(isPairing = false) }
            if (connected) {
                repository.setRoom(device.id, cleanRoom)
                extras.update {
                    it.copy(
                        modal = ConfirmationModalData(
                            title = "Device Paired",
                            description = "${device.name} in $cleanRoom was paired and connected."
                        )
                    )
                }
            }
            onResult(connected)
        }
    }

    /** Connects to a saved TV. */
    fun connectTo(deviceId: String, onResult: ((Boolean) -> Unit)? = null) {
        val device = repository.getDevice(deviceId) ?: run {
            onResult?.invoke(false)
            return
        }
        startConnect(device, removeIfFailed = false, onResult = onResult)
    }

    /** The user chose to disconnect. */
    fun disconnect() {
        autoReconnect = false
        cancelConnectAttempt()
    }

    /** The user left the pairing screen while pairing was running. */
    fun cancelPairing() {
        extras.update { it.copy(isPairing = false) }
        cancelConnectAttempt()
    }

    /** The app came to the foreground: reconnect to the last TV if appropriate. */
    fun onAppStarted() {
        if (!autoReconnect) return

        when (controller.connectionState.value) {
            TvConnectionState.Connected,
            TvConnectionState.Connecting,
            TvConnectionState.WaitingForApproval,
            is TvConnectionState.Reconnecting -> return
            else -> Unit
        }

        val device = repository.lastConnectedId?.let { repository.getDevice(it) } ?: return

        // Opening the app must never switch the TV on by itself, so no wake-up signal here
        startConnect(device, removeIfFailed = false, allowWake = false, onResult = null)
    }

    /** The app left the foreground: close the connection so nothing stays open in the background. */
    fun onAppStopped(isChangingConfiguration: Boolean) {
        // A screen rotation also stops the screen. Keep the connection for that.
        if (isChangingConfiguration) return
        cancelConnectAttempt()
    }

    private fun startConnect(
        device: TvDevice,
        removeIfFailed: Boolean,
        allowWake: Boolean = true,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        connectJob?.cancel()
        autoReconnect = true
        if (_activeDeviceId.value != device.id) _currentSource.value = null
        _activeDeviceId.value = device.id
        unpairedNewDeviceId = if (removeIfFailed) device.id else null

        useControllerFor(device.brand)

        connectJob = viewModelScope.launch {
            var target = device
            controller.connect(target)

            var state = controller.connectionState.value

            // A TV we have used before that can't be reached has usually either moved to a new IP
            // address (the router handed out a new one) or been switched off. Try both remedies.
            if (!removeIfFailed && state.isNotFoundOnNetwork()) {
                val moved = relocate(target)

                if (moved != null && moved.ipAddress != target.ipAddress) {
                    target = moved
                    controller.connect(target)
                    state = controller.connectionState.value
                } else if (allowWake && moved == null && target.macAddress != null && discovery.wake(target.macAddress!!)) {
                    say("Sent a wake-up signal to the TV. Trying again...")
                    delay(WAKE_WAIT_MS)
                    controller.connect(target)
                    state = controller.connectionState.value
                }
            }

            val connected = state is TvConnectionState.Connected

            if (connected) {
                unpairedNewDeviceId = null
                rememberIdentity(target)
            } else {
                discardUnpairedDevice()
                if (state is TvConnectionState.Failed) {
                    say(state.error.message + (state.detail?.let { " ($it)" } ?: ""))
                }
            }

            onResult?.invoke(connected)
        }
    }

    private fun TvConnectionState.isNotFoundOnNetwork(): Boolean =
        this is TvConnectionState.Failed &&
            (error == TvError.Unreachable || error == TvError.Timeout)

    /**
     * Looks for a saved TV on the Wi-Fi network by what identifies it (not by its IP address)
     * and saves its current address. Returns the TV with its current details, or null if it isn't there.
     */
    private suspend fun relocate(device: TvDevice): TvDevice? {
        if (!isOnWifi()) return null

        say("Looking for ${device.name} on your Wi-Fi...")

        val found = mutableListOf<DiscoveredTv>()
        withTimeoutOrNull(RELOCATE_TIMEOUT_MS) { discovery.scan().collect { found += it } }

        val sameBrandSaved = devices.value.count { it.brand == device.brand }
        val match = Relocation.pick(device, sameBrandSaved, found) ?: return null

        if (match.ipAddress != device.ipAddress) {
            repository.updateAddress(device.id, match.ipAddress)
        }
        repository.updateIdentity(device.id, match.uid, match.mac)
        return repository.getDevice(device.id)
    }

    /** Older saved TVs have no identity yet. Fill it in the first time they connect, so they can be found later. */
    private fun rememberIdentity(device: TvDevice) {
        if (device.brand != TvBrand.Samsung && device.brand != TvBrand.Roku) return
        if (device.uid != null && device.macAddress != null) return

        viewModelScope.launch {
            val info = discovery.describe(device.ipAddress, device.brand)
            repository.updateIdentity(device.id, info.uid, info.mac)
        }
    }

    /** Makes the controller of [brand] the active one, closing the previous brand's connection. */
    private fun useControllerFor(brand: TvBrand) {
        val next = controllerFor(brand)
        val previous = controller
        if (previous === next) return

        viewModelScope.launch { previous.disconnect() }
        _controller.value = next
    }

    private fun cancelConnectAttempt() {
        extras.update { it.copy(isPairing = false) }
        pairJob?.cancel()
        pairJob = null
        connectJob?.cancel()
        connectJob = null
        discardUnpairedDevice()
        viewModelScope.launch { controller.disconnect() }
    }

    private fun discardUnpairedDevice() {
        val id = unpairedNewDeviceId ?: return
        unpairedNewDeviceId = null
        repository.removeDevice(id)
        if (_activeDeviceId.value == id) _activeDeviceId.value = null
    }

    // DISCOVERY AND ROOMS

    /** Looks for TVs on the Wi-Fi network. They appear in [discoveryState] as they are found. */
    fun startDiscovery() {
        discoveryJob?.cancel()
        val generation = ++scanGeneration
        _discoveryState.value = DiscoveryState(scanning = true)

        discoveryJob = viewModelScope.launch {
            try {
                discovery.scan().collect { tv ->
                    _discoveryState.update { state ->
                        state.copy(found = (state.found + tv).sortedByDescending { it.brand.supported })
                    }
                }
            } finally {
                if (generation == scanGeneration) {
                    _discoveryState.update { it.copy(scanning = false, finished = true) }
                }
            }
        }
    }

    fun stopDiscovery() {
        scanGeneration++
        discoveryJob?.cancel()
        discoveryJob = null
        _discoveryState.update { it.copy(scanning = false) }
    }

    /** Forgets a paired TV, including its saved pairing. Disconnects first if it is the active one. */
    fun removeDevice(deviceId: String) {
        if (_activeDeviceId.value == deviceId) {
            connectJob?.cancel()
            connectJob = null
            unpairedNewDeviceId = null
            viewModelScope.launch { controller.disconnect() }
            _activeDeviceId.value = null
            _currentSource.value = null
        }
        repository.removeDevice(deviceId)
        say("TV removed.")
    }

    /** Saves which room a TV is in. */
    fun setRoom(deviceId: String, room: String) {
        repository.setRoom(deviceId, room)
    }

    // COMMANDS

    /** Presses a remote button on the TV. Failures are shown to the user; successes are silent. */
    fun sendKey(key: TvKey) {
        viewModelScope.launch {
            if (controller.connectionState.value !is TvConnectionState.Connected) {
                if (key == TvKey.Power) tryPowerOn() else say("Not connected to a TV.")
                return@launch
            }

            when (val result = controller.sendKey(key)) {
                CommandResult.Sent -> if (key == TvKey.Power) {
                    // A TV in standby may keep the connection open, so we can't rely on it
                    // dropping. After Power we no longer know the TV's state: report Disconnected.
                    turnedOffByApp = true
                    controller.disconnect()
                }
                is CommandResult.Failed -> say(result.reason)
                is CommandResult.Unsupported -> say(result.reason)
            }
        }
    }

    /**
     * EXPERIMENT: after the app turned the TV off, try to reach it again and press Power.
     * Whether the H5000F still answers while in standby is not confirmed.
     */
    private fun tryPowerOn() {
        val device = repository.lastConnectedId?.let { repository.getDevice(it) }

        // A TV whose network address we know can be woken with a Wake-on-LAN packet (on Samsung
        // this needs "Power on with Mobile" switched on in the TV's network settings).
        val mac = device?.macAddress
        if (device != null && mac != null && device.brand != TvBrand.Roku) {
            say("Sending a wake-up signal to the TV...")
            viewModelScope.launch {
                if (!discovery.wake(mac)) {
                    say("Couldn't send the wake-up signal. Is your phone on Wi-Fi?")
                    return@launch
                }
                delay(WAKE_WAIT_MS)
                startConnect(device, removeIfFailed = false, allowWake = false) { connected ->
                    if (connected) {
                        turnedOffByApp = false
                        viewModelScope.launch {
                            val result = controller.sendKey(TvKey.Power)
                            if (result is CommandResult.Failed) say(result.reason)
                        }
                    } else {
                        say("The TV didn't answer, so it can't be switched on from the app.")
                    }
                }
            }
            return
        }

        if (!turnedOffByApp || device == null) {
            say("The TV is not connected. Turning it on from standby isn't supported yet.")
            return
        }

        say("Trying to reach the TV...")

        startConnect(device, removeIfFailed = false) { connected ->
            if (connected) {
                turnedOffByApp = false
                viewModelScope.launch {
                    val result = controller.sendKey(TvKey.Power)
                    if (result is CommandResult.Failed) say(result.reason)
                }
            } else {
                say("The TV didn't answer, so it can't be switched on from the app.")
            }
        }
    }

    /** Switches the TV to another input. Takes a few seconds for HDMI. */
    fun selectSource(source: TvSource) {
        if (controller.connectionState.value !is TvConnectionState.Connected) {
            say("Not connected to a TV.")
            return
        }
        if (sourceJob?.isActive == true) {
            say("Still changing the input...")
            return
        }

        say("Switching to ${source.displayName}...")

        sourceJob = viewModelScope.launch {
            when (val result = controller.selectSource(source)) {
                CommandResult.Sent -> _currentSource.value = source
                is CommandResult.Failed -> say(result.reason)
                is CommandResult.Unsupported -> say(result.reason)
            }
        }
    }

    /** Sends text to the TV. [onSent] runs only if the text was actually sent. */
    fun sendText(text: String, onSent: () -> Unit) {
        viewModelScope.launch {
            if (controller.connectionState.value !is TvConnectionState.Connected) {
                say("Not connected to a TV.")
                return@launch
            }
            if (text.isEmpty()) {
                say("Type some text first.")
                return@launch
            }

            when (val result = controller.sendText(text)) {
                CommandResult.Sent -> onSent()
                is CommandResult.Failed -> say(result.reason)
                is CommandResult.Unsupported -> say(result.reason)
            }
        }
    }

    // SCREEN ACTIONS (called by the design's screens)

    /** Makes a saved TV the active one by connecting to it. */
    fun selectDevice(deviceId: String) {
        if (_activeDeviceId.value == deviceId && connectionState.value !is TvConnectionState.Disconnected &&
            connectionState.value !is TvConnectionState.Failed
        ) return
        connectTo(deviceId)
    }

    fun prepareDeviceDetails(deviceId: String) {
        extras.update { it.copy(detailDeviceId = deviceId) }
    }

    /** Remembers which brand was tapped on the Devices screen, so Add Device can focus on it. */
    fun setDiscoveryBrand(brand: TvBrand?) {
        extras.update { it.copy(discoveryBrand = brand) }
    }

    fun prepareSourceSelection() {
        extras.update { it.copy(pendingSource = _currentSource.value) }
    }

    fun selectPendingSource(source: TvSource) {
        extras.update { it.copy(pendingSource = source) }
    }

    /** Sends the highlighted input to the TV. [onApplied] runs only if a command could be sent. */
    fun applySelectedSource(onApplied: () -> Unit) {
        val source = uiState.value.pendingSource
        if (source == null) {
            showModal("Choose an Input", "Pick an input from the list first.")
            return
        }
        if (controller.connectionState.value !is TvConnectionState.Connected) {
            showModal("Not Connected", "Connect to a TV before changing the input.")
            return
        }
        selectSource(source)
        onApplied()
    }

    fun togglePower() = sendKey(TvKey.Power)

    /** Play/pause: the TV doesn't say whether it is playing, so the app keeps track of its own presses. */
    fun togglePlayPause() {
        val playing = extras.value.isPlaying
        sendKey(if (playing) TvKey.Pause else TvKey.Play)
        extras.update { it.copy(isPlaying = !playing) }
    }

    fun updateKeyboardText(text: String) {
        extras.update { it.copy(keyboardText = text) }
    }

    fun appendKeyboardInput(value: String) {
        extras.update { it.copy(keyboardText = it.keyboardText + value) }
    }

    fun backspaceKeyboardInput() {
        extras.update { it.copy(keyboardText = it.keyboardText.dropLast(1)) }
    }

    fun sendTextToTv() {
        val text = extras.value.keyboardText
        val name = devices.value.firstOrNull { it.id == _activeDeviceId.value }?.name ?: "your TV"
        sendText(text) {
            extras.update {
                it.copy(
                    keyboardText = "",
                    modal = ConfirmationModalData("Sent to TV", "Your text \"$text\" was sent to $name.")
                )
            }
        }
    }

    fun toggleHapticFeedback() {
        val next = !_prefs.value.hapticFeedbackEnabled
        uiPrefsFile.edit().putBoolean("haptic", next).apply()
        _prefs.update { it.copy(hapticFeedbackEnabled = next) }
    }

    fun toggleButtonSounds() {
        val next = !_prefs.value.buttonSoundsEnabled
        uiPrefsFile.edit().putBoolean("sounds", next).apply()
        _prefs.update { it.copy(buttonSoundsEnabled = next) }
    }

    /** Passes the code the user typed to the TV that asked for it. */
    fun submitPairingCode(code: String) {
        controller.submitPairingCode(code)
    }

    /** The user closed the code box without entering a code. */
    fun cancelPairingCode() {
        cancelPairing()
        disconnect()
    }

    fun dismissConfirmationModal() {
        extras.update { it.copy(modal = null) }
    }

    private fun showModal(title: String, description: String) {
        extras.update { it.copy(modal = ConfirmationModalData(title, description)) }
    }

    // HELPERS

    private fun controllerFor(brand: TvBrand): TvRemoteController = controllers.getOrPut(brand) {
        when (brand) {
            TvBrand.Samsung -> SamsungTvController(repository, viewModelScope)
            TvBrand.LG -> LgTvController(repository, viewModelScope)
            TvBrand.Roku -> RokuTvController(repository, viewModelScope)
            TvBrand.GoogleTv -> GoogleTvController(repository, viewModelScope)
            TvBrand.Hisense -> HisenseTvController(repository, viewModelScope)
        }
    }

    private fun pickPrimary(saved: List<TvDevice>, activeId: String?): TvDevice? =
        saved.firstOrNull { it.id == activeId }
            ?: saved.firstOrNull { it.id == repository.lastConnectedId }
            ?: saved.firstOrNull()

    @Suppress("DEPRECATION")
    private fun isOnWifi(): Boolean = connectivityManager.allNetworks.any { network ->
        connectivityManager.getNetworkCapabilities(network)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    private fun say(text: String) {
        _banner.value = text
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch {
            delay(BANNER_MS)
            _banner.value = null
        }
    }

    /** Lets the screen show a message (for example when a permission is refused). */
    fun showMessage(text: String) = say(text)

    override fun onCleared() {
        discoveryJob?.cancel()
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (e: IllegalArgumentException) {
            // Already unregistered
        }
        controllers.values.forEach { it.release() }
        super.onCleared()
    }

    private companion object {
        /** How long to look for a TV that has moved to a new IP address. */
        const val RELOCATE_TIMEOUT_MS = 15_000L

        /** How long a TV needs to wake up after a Wake-on-LAN packet. */
        const val WAKE_WAIT_MS = 8_000L

        /** How long a message stays on screen. */
        const val BANNER_MS = 3_500L
    }
}

/** What the Add Device screen shows while looking for TVs. */
data class DiscoveryState(
    val scanning: Boolean = false,
    val finished: Boolean = false,
    val found: List<DiscoveredTv> = emptyList()
)

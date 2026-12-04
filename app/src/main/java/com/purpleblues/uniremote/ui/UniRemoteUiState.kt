package com.purpleblues.uniremote.ui

import com.purpleblues.uniremote.model.ConfirmationModalData
import com.purpleblues.uniremote.model.TvBrand
import com.purpleblues.uniremote.model.TvSource
import com.purpleblues.uniremote.viewmodel.DiscoveryState

/** How a status label should be coloured. */
enum class StatusKind { Positive, Neutral, Busy, Warning, Error }

/** A saved TV as the screens show it, with its real connection status already worked out. */
data class TvDeviceUi(
    val id: String,
    val name: String,
    val brand: TvBrand,
    val room: String,
    val ipAddress: String,
    /** True only while a real, open connection to this TV exists. */
    val isConnected: Boolean,
    val statusLabel: String,
    val statusKind: StatusKind
)

data class UserPrefs(
    val hapticFeedbackEnabled: Boolean = true,
    val buttonSoundsEnabled: Boolean = false
)

/** Everything the screens read. Built by [com.purpleblues.uniremote.viewmodel.UniRemoteViewModel]. */
data class UniRemoteUiState(
    val devices: List<TvDeviceUi> = emptyList(),
    val selectedDevice: TvDeviceUi? = null,
    val detailDevice: TvDeviceUi? = null,
    /** Real Wi-Fi status of the phone. */
    val wifiAvailable: Boolean = false,
    val preferences: UserPrefs = UserPrefs(),
    val discovery: DiscoveryState = DiscoveryState(),
    /** Brand picked on the Devices screen, used to filter what the Add Device screen lists. */
    val discoveryBrand: TvBrand? = null,
    val isPairing: Boolean = false,
    /** True while a TV is showing a code that the user must type into the app. */
    val pairingCodeRequested: Boolean = false,
    val pairingStatus: String? = null,
    val keyboardText: String = "",
    /** The input highlighted on the Source screen (not applied until the user confirms). */
    val pendingSource: TvSource? = null,
    /** The last input chosen in this app. The TV doesn't report its input, so this can be stale. */
    val currentSource: TvSource? = null,
    val isPlaying: Boolean = true,
    val banner: String? = null,
    val confirmationModal: ConfirmationModalData? = null
)

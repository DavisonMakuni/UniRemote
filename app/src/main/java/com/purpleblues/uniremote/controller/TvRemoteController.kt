package com.purpleblues.uniremote.controller

import com.purpleblues.uniremote.model.CommandResult
import com.purpleblues.uniremote.model.TvConnectionState
import com.purpleblues.uniremote.model.TvDevice
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Used by brands that never ask for a pairing code. */
internal val NoPairingCode: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

/**
 * The common interface every TV brand implements.
 * The UI and ViewModel only talk to this, never to a brand directly,
 * so a new brand is added by writing one new class.
 */
interface TvRemoteController {

    /** Live connection status. Only reports Connected for a real connection. */
    val connectionState: StateFlow<TvConnectionState>

    /**
     * True while the TV is showing a pairing code that the user has to type into the app
     * (Google TV and some Hisense TVs). The app shows a code box while this is true.
     */
    val pairingCodeRequested: StateFlow<Boolean> get() = NoPairingCode

    /** Gives the controller the code the user typed. Does nothing for brands without codes. */
    fun submitPairingCode(code: String) = Unit

    /** Opens a connection to [device]. Progress is reported through [connectionState]. */
    suspend fun connect(device: TvDevice)

    /** Closes the connection. */
    suspend fun disconnect()

    /** Sends one remote button press. */
    suspend fun sendKey(key: TvKey): CommandResult

    /**
     * Asks the TV to switch to [source]. Brands that can't jump straight to an input
     * use the closest thing they support. The TV doesn't confirm which input it ends up on.
     */
    suspend fun selectSource(source: TvSource): CommandResult

    /** Sends text to the TV's on-screen text field, if the brand supports it. */
    suspend fun sendText(text: String): CommandResult

    /** Frees resources. Call when the controller is no longer needed. */
    fun release()
}

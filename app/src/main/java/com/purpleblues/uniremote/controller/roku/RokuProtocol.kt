package com.purpleblues.uniremote.controller.roku

import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import java.net.URLEncoder

/**
 * Roku's "External Control Protocol" (ECP): plain HTTP on port 8060, no pairing and no login.
 * Used by Roku devices and by Roku TVs (TCL, Hisense Roku models, Philips, Sharp, Insignia, onn.).
 *
 * Plain functions with no networking, so they can be unit tested.
 * NOT YET CONFIRMED on a real Roku TV.
 */
object RokuProtocol {

    const val PORT = 8060

    fun baseUrl(ipAddress: String) = "http://$ipAddress:$PORT"

    fun deviceInfoUrl(ipAddress: String) = "${baseUrl(ipAddress)}/query/device-info"

    fun keyUrl(ipAddress: String, rokuKey: String) = "${baseUrl(ipAddress)}/keypress/$rokuKey"

    /** The Roku name for a button, or null if Roku has no such button. */
    fun keyName(key: TvKey): String? = when (key) {
        TvKey.Power -> "Power"
        TvKey.VolumeUp -> "VolumeUp"
        TvKey.VolumeDown -> "VolumeDown"
        TvKey.Mute -> "VolumeMute"
        TvKey.ChannelUp -> "ChannelUp"
        TvKey.ChannelDown -> "ChannelDown"
        TvKey.Up -> "Up"
        TvKey.Down -> "Down"
        TvKey.Left -> "Left"
        TvKey.Right -> "Right"
        TvKey.Ok -> "Select"
        TvKey.Back -> "Back"
        TvKey.Home -> "Home"
        TvKey.Menu -> "Info" // the "*" options button
        TvKey.Play -> "Play" // Roku's Play button toggles play and pause
        TvKey.Pause -> "Play"
        TvKey.Rewind -> "Rev"
        TvKey.FastForward -> "Fwd"
        TvKey.Stop, TvKey.Source -> null
    }

    /** The Roku button that switches to [source]. */
    fun sourceKey(source: TvSource): String = when (source) {
        TvSource.Tv -> "InputTuner"
        TvSource.Hdmi1 -> "InputHDMI1"
        TvSource.Hdmi2 -> "InputHDMI2"
    }

    /** One typed character as a Roku key, for example "a" becomes "Lit_a" and a space "Lit_%20". */
    fun literalKey(character: Char): String =
        // URLEncoder writes a space as "+", which in a URL path would mean a real plus sign
        "Lit_" + URLEncoder.encode(character.toString(), "UTF-8").replace("+", "%20")
}

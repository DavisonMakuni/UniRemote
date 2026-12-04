package com.purpleblues.uniremote.controller.samsung

import com.purpleblues.uniremote.model.TvError
import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import org.json.JSONException
import org.json.JSONObject
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Base64
import javax.net.ssl.SSLException

/** What the TV told us over the WebSocket. */
sealed interface SamsungEvent {
    /** The TV accepted us. [token] is the pairing token to reuse next time, if it sent one. */
    data class Connected(val token: String?) : SamsungEvent

    /** The user chose Deny (or the TV rejected our token). */
    data object Unauthorized : SamsungEvent

    /** Nobody answered the approval popup on the TV. */
    data object TimedOut : SamsungEvent

    /** Any other message. Ignored. */
    data object Other : SamsungEvent
}

/**
 * The Samsung "remote control" WebSocket protocol, as a set of plain functions
 * with no networking, so they can be unit tested.
 *
 * NOTE: the message formats below come from community documentation of Samsung's
 * Tizen remote API and have NOT yet been confirmed on a Samsung H5000F.
 */
object SamsungProtocol {

    const val SECURE_PORT = 8002
    const val APP_NAME = "UniRemote"

    /** The address to connect to. The token is left out the first time we pair. */
    fun buildUrl(ipAddress: String, token: String?): String {
        val name = Base64.getEncoder().encodeToString(APP_NAME.toByteArray(Charsets.UTF_8))
        val base = "wss://$ipAddress:$SECURE_PORT/api/v2/channels/samsung.remote.control" +
            "?name=${URLEncoder.encode(name, "UTF-8")}"
        return if (token.isNullOrEmpty()) base else "$base&token=${URLEncoder.encode(token, "UTF-8")}"
    }

    /** Reads one message from the TV. */
    fun parseEvent(text: String): SamsungEvent {
        return try {
            val json = JSONObject(text)
            when (json.optString("event")) {
                "ms.channel.connect" -> {
                    val token = json.optJSONObject("data")?.optString("token").orEmpty()
                    SamsungEvent.Connected(token.ifEmpty { null })
                }
                "ms.channel.unauthorized" -> SamsungEvent.Unauthorized
                "ms.channel.timeOut" -> SamsungEvent.TimedOut
                else -> SamsungEvent.Other
            }
        } catch (e: JSONException) {
            SamsungEvent.Other
        }
    }

    /** The Samsung name for each remote button. */
    fun keyCode(key: TvKey): String = when (key) {
        TvKey.Power -> "KEY_POWER"
        TvKey.VolumeUp -> "KEY_VOLUP"
        TvKey.VolumeDown -> "KEY_VOLDOWN"
        TvKey.Mute -> "KEY_MUTE"
        TvKey.ChannelUp -> "KEY_CHUP"
        TvKey.ChannelDown -> "KEY_CHDOWN"
        TvKey.Up -> "KEY_UP"
        TvKey.Down -> "KEY_DOWN"
        TvKey.Left -> "KEY_LEFT"
        TvKey.Right -> "KEY_RIGHT"
        TvKey.Ok -> "KEY_ENTER"
        TvKey.Back -> "KEY_RETURN"
        TvKey.Home -> "KEY_HOME"
        TvKey.Menu -> "KEY_MENU"
        TvKey.Play -> "KEY_PLAY"
        TvKey.Pause -> "KEY_PAUSE"
        TvKey.Stop -> "KEY_STOP"
        TvKey.Rewind -> "KEY_REWIND"
        TvKey.FastForward -> "KEY_FF"
        TvKey.Source -> "KEY_SOURCE"
    }

    /** The message that presses one remote button. */
    fun keyMessage(keyCode: String): String =
        JSONObject()
            .put("method", "ms.remote.control")
            .put(
                "params",
                JSONObject()
                    .put("Cmd", "Click")
                    .put("DataOfCmd", keyCode)
                    .put("Option", "false")
                    .put("TypeOfRemote", "SendRemoteKey")
            )
            .toString()

    /** The message that types text into the TV's on-screen text field. */
    fun textMessage(text: String): String =
        JSONObject()
            .put("method", "ms.remote.control")
            .put(
                "params",
                JSONObject()
                    .put("Cmd", Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8)))
                    .put("DataOfCmd", "base64")
                    .put("Option", "false")
                    .put("TypeOfRemote", "SendInputString")
            )
            .toString()

    // SOURCE (INPUT) SELECTION
    //
    // TVs from 2021 on ignore the direct HDMI keys, so for HDMI we open the Source menu,
    // move to the first tile, step right to the wanted tile and press OK.
    // These numbers are a best guess for the H5000F and NOT yet confirmed on the TV:
    // change them here if the TV ends up on the wrong input.

    /** Left presses used to be sure we are on the first tile, wherever the menu opened. */
    const val SOURCE_MENU_LEFT_PRESSES = 6

    /** Position of each input in the Source menu, counting from 0 at the left. */
    private val SOURCE_MENU_TILE = mapOf(
        TvSource.Hdmi1 to 0,
        TvSource.Hdmi2 to 1
    )

    /**
     * The key codes to press, in order, to switch to [source].
     * For HDMI the first code opens the menu and the TV needs a moment before the rest.
     */
    fun sourceKeys(source: TvSource): List<String> {
        if (source == TvSource.Tv) return listOf("KEY_TV")

        val tile = SOURCE_MENU_TILE.getValue(source)
        return listOf("KEY_SOURCE") +
            List(SOURCE_MENU_LEFT_PRESSES) { "KEY_LEFT" } +
            List(tile) { "KEY_RIGHT" } +
            "KEY_ENTER"
    }

    /** Turns a networking failure into a clear, user-facing error. */
    fun errorFor(failure: Throwable, certificateMismatch: Boolean): TvError {
        if (certificateMismatch) return TvError.CertificateChanged
        if (failure is SecurityException || mentionsPermissionDenied(failure)) {
            return TvError.LocalNetworkDenied
        }
        return when (failure) {
            is SocketTimeoutException -> TvError.Timeout
            is SocketException, is UnknownHostException -> TvError.Unreachable
            is SSLException, is ProtocolException -> TvError.Protocol
            else -> TvError.Unknown
        }
    }

    private fun mentionsPermissionDenied(failure: Throwable): Boolean {
        var current: Throwable? = failure
        var depth = 0
        while (current != null && depth < 5) {
            val message = current.message.orEmpty()
            if (message.contains("EPERM") ||
                message.contains("Operation not permitted", ignoreCase = true) ||
                message.contains("Permission denied", ignoreCase = true)
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }
}

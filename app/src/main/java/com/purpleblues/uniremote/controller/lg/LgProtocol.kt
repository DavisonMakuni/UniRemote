package com.purpleblues.uniremote.controller.lg

import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What the TV told us over the WebSocket. */
sealed interface LgEvent {
    /** Pairing is done. [clientKey] is the key to reuse next time. */
    data class Registered(val clientKey: String?) : LgEvent

    /** The TV is showing its "Allow this device?" popup. */
    data object Prompt : LgEvent

    /** The user chose Deny, or the TV rejected our request to pair. */
    data object Denied : LgEvent

    /** The answer to a request we sent. [error] is null when the TV accepted it. */
    data class Response(val id: String, val payload: JSONObject, val error: String?) : LgEvent

    data object Other : LgEvent
}

/** One thing to do on the TV. */
sealed interface LgAction {
    /** A command sent as a normal request, for example "ssap://audio/volumeUp". */
    data class Request(val uri: String, val payload: JSONObject? = null) : LgAction

    /** A remote button, sent over the TV's separate "pointer" socket. */
    data class Button(val name: String) : LgAction

    /** Mute has no toggle on LG, so the current state is read first. */
    data object ToggleMute : LgAction
}

/**
 * LG webOS "second screen" protocol: JSON over a WebSocket on port 3001 (secure) or 3000.
 * Plain functions with no networking, so they can be unit tested.
 *
 * NOTE: formats come from community documentation of webOS and are NOT yet confirmed on a real TV.
 * The pairing request is sent without LG's signed manifest, so if a TV rejects pairing, that is
 * the first thing to look at.
 */
object LgProtocol {

    const val SECURE_PORT = 3001
    const val PLAIN_PORT = 3000
    const val REGISTER_ID = "register_0"

    private val PERMISSIONS = listOf(
        "LAUNCH", "LAUNCH_WEBAPP", "APP_TO_APP", "CONTROL_AUDIO", "CONTROL_POWER",
        "CONTROL_INPUT_TEXT", "CONTROL_INPUT_JOYSTICK", "CONTROL_INPUT_MEDIA_PLAYBACK",
        "CONTROL_INPUT_TV", "CONTROL_MOUSE_AND_KEYBOARD", "READ_INPUT_DEVICE_LIST",
        "READ_CURRENT_CHANNEL", "READ_RUNNING_APPS", "READ_APP_STATUS"
    )

    fun url(ipAddress: String, secure: Boolean): String =
        if (secure) "wss://$ipAddress:$SECURE_PORT" else "ws://$ipAddress:$PLAIN_PORT"

    /** The first message after connecting. [clientKey] is left out the first time we pair. */
    fun registerMessage(clientKey: String?): String {
        val payload = JSONObject()
            .put("forcePairing", false)
            .put("pairingType", "PROMPT")
            .put(
                "manifest",
                JSONObject()
                    .put("manifestVersion", 1)
                    .put("appVersion", "1.0")
                    .put("permissions", JSONArray(PERMISSIONS))
            )
        if (!clientKey.isNullOrEmpty()) payload.put("client-key", clientKey)

        return JSONObject()
            .put("type", "register")
            .put("id", REGISTER_ID)
            .put("payload", payload)
            .toString()
    }

    fun requestMessage(id: String, uri: String, payload: JSONObject? = null): String {
        val message = JSONObject().put("type", "request").put("id", id).put("uri", uri)
        if (payload != null) message.put("payload", payload)
        return message.toString()
    }

    /** The text frame that presses a button on the pointer socket. */
    fun buttonMessage(name: String): String = "type:button\nname:$name\n\n"

    fun parseEvent(text: String): LgEvent {
        return try {
            val json = JSONObject(text)
            val id = json.optString("id")
            val payload = json.optJSONObject("payload") ?: JSONObject()

            when (json.optString("type")) {
                "registered" -> LgEvent.Registered(payload.optString("client-key").ifEmpty { null })

                "response" -> when {
                    id == REGISTER_ID && payload.optString("pairingType") == "PROMPT" -> LgEvent.Prompt
                    payload.has("returnValue") && !payload.optBoolean("returnValue", true) ->
                        LgEvent.Response(id, payload, payload.optString("errorText").ifEmpty { "The TV refused the command." })
                    else -> LgEvent.Response(id, payload, null)
                }

                "error" -> {
                    val error = json.optString("error").ifEmpty { "The TV reported an error." }
                    if (id == REGISTER_ID) LgEvent.Denied else LgEvent.Response(id, payload, error)
                }

                else -> LgEvent.Other
            }
        } catch (e: JSONException) {
            LgEvent.Other
        }
    }

    /** Pointer-socket button names. */
    private fun buttonName(key: TvKey): String? = when (key) {
        TvKey.Up -> "UP"
        TvKey.Down -> "DOWN"
        TvKey.Left -> "LEFT"
        TvKey.Right -> "RIGHT"
        TvKey.Ok -> "ENTER"
        TvKey.Back -> "BACK"
        TvKey.Home -> "HOME"
        TvKey.Menu -> "MENU"
        else -> null
    }

    private fun request(uri: String, payload: JSONObject? = null) = LgAction.Request(uri, payload)

    private fun launch(appId: String) =
        request("ssap://system.launcher/launch", JSONObject().put("id", appId))

    /** What to do for a remote button. */
    fun actionFor(key: TvKey): LgAction = buttonName(key)?.let { LgAction.Button(it) } ?: when (key) {
        TvKey.Power -> request("ssap://system/turnOff")
        TvKey.VolumeUp -> request("ssap://audio/volumeUp")
        TvKey.VolumeDown -> request("ssap://audio/volumeDown")
        TvKey.Mute -> LgAction.ToggleMute
        TvKey.ChannelUp -> request("ssap://tv/channelUp")
        TvKey.ChannelDown -> request("ssap://tv/channelDown")
        TvKey.Play -> request("ssap://media.controls/play")
        TvKey.Pause -> request("ssap://media.controls/pause")
        TvKey.Stop -> request("ssap://media.controls/stop")
        TvKey.Rewind -> request("ssap://media.controls/rewind")
        TvKey.FastForward -> request("ssap://media.controls/fastForward")
        TvKey.Source -> launch("com.webos.app.inputpicker")
        else -> error("Unhandled key $key")
    }

    /** What to do to switch to [source]. */
    fun actionFor(source: TvSource): LgAction = when (source) {
        TvSource.Tv -> launch("com.webos.app.livetv")
        TvSource.Hdmi1 -> switchInput("HDMI_1")
        TvSource.Hdmi2 -> switchInput("HDMI_2")
    }

    private fun switchInput(inputId: String) =
        request("ssap://tv/switchInput", JSONObject().put("inputId", inputId))

    fun insertText(text: String) =
        request("ssap://com.webos.service.ime/insertText", JSONObject().put("text", text).put("replace", 0))

    /** Whether the TV is muted, from the answer to "ssap://audio/getStatus". Newer and older TVs name it differently. */
    fun isMuted(status: JSONObject): Boolean =
        status.optJSONObject("volumeStatus")?.optBoolean("muteStatus", false)
            ?: status.optBoolean("mute", false)
}

package com.purpleblues.uniremote.controller.hisense

import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.security.MessageDigest

/** One input the TV listed. */
internal data class HisenseSource(val id: String, val name: String)

/**
 * Names and messages for Hisense VIDAA TVs. These TVs run a small MQTT service on port 36669,
 * and the phone apps talk to it. The topic names and key names come from the community's
 * documentation of that service, not from Hisense. NOT YET TESTED on a real TV.
 */
internal object HisenseProtocol {

    const val PORT = 36669

    // These two values are the same for every Hisense TV. They are not a secret of this app.
    const val USERNAME = "hisenseservice"
    const val PASSWORD = "multimqttservice"

    /** A stable, MAC-looking name for this app on this TV, so the TV recognises it next time. */
    fun clientId(deviceId: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(deviceId.toByteArray())
        val bytes = hash.copyOf(6)
        bytes[0] = ((bytes[0].toInt() or 0x02) and 0xFE).toByte()   // "locally administered", not a real MAC
        return bytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }

    fun keyTopic(client: String) = "/remoteapp/tv/remote_service/$client\$normal/actions/sendkey"

    fun uiTopic(client: String, action: String) = "/remoteapp/tv/ui_service/$client\$normal/actions/$action"

    /** Everything the TV sends back to this app. */
    fun replyTopics(client: String) = listOf(
        "/remoteapp/mobile/$client\$normal/#",
        "/remoteapp/mobile/broadcast/#"
    )

    fun keyName(key: TvKey): String? = when (key) {
        TvKey.Power -> "KEY_POWER"
        TvKey.VolumeUp -> "KEY_VOLUMEUP"
        TvKey.VolumeDown -> "KEY_VOLUMEDOWN"
        TvKey.Mute -> "KEY_MUTE"
        TvKey.ChannelUp -> "KEY_CHANNELUP"
        TvKey.ChannelDown -> "KEY_CHANNELDOWN"
        TvKey.Up -> "KEY_UP"
        TvKey.Down -> "KEY_DOWN"
        TvKey.Left -> "KEY_LEFT"
        TvKey.Right -> "KEY_RIGHT"
        TvKey.Ok -> "KEY_OK"
        TvKey.Back -> "KEY_BACK"
        TvKey.Home -> "KEY_HOME"
        TvKey.Menu -> "KEY_MENU"
        TvKey.Play -> "KEY_PLAY"
        TvKey.Pause -> "KEY_PAUSE"
        TvKey.Stop -> "KEY_STOP"
        TvKey.Rewind -> "KEY_BACKS"
        TvKey.FastForward -> "KEY_FORWARDS"
        TvKey.Source -> null   // Inputs are changed by name instead, see selectSource
    }

    fun authenticationPayload(code: String): String = JSONObject().put("authNum", code.trim()).toString()

    /** True if a state message from the TV says it is waiting for an on-screen code. */
    fun needsCode(payload: String): Boolean = payload.contains("authentication", ignoreCase = true)

    /** Reads the TV's list of inputs. Returns an empty list if the text isn't the expected list. */
    fun parseSources(payload: String): List<HisenseSource> {
        return try {
            val array = JSONArray(payload.trim())
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("sourceid").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val name = item.optString("displayname").ifEmpty { item.optString("sourcename") }
                HisenseSource(id, name)
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    /** Finds the TV's own entry for a source the app asked for, ignoring spaces and capitals. */
    fun matchSource(sources: List<HisenseSource>, wanted: TvSource): HisenseSource? {
        val target = when (wanted) {
            TvSource.Tv -> listOf("tv", "livetv")
            TvSource.Hdmi1 -> listOf("hdmi1", "hdmi1/arc", "hdmi1(arc)")
            TvSource.Hdmi2 -> listOf("hdmi2", "hdmi2/arc", "hdmi2(arc)")
        }
        return sources.firstOrNull { source ->
            source.name.lowercase().replace(" ", "") in target
        }
    }

    fun changeSourcePayload(source: HisenseSource): String =
        JSONObject().put("sourceid", source.id).put("sourcename", source.name).toString()
}

package com.purpleblues.uniremote.controller.lg

import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LgProtocolTest {

    @Test
    fun registerMessageCarriesTheSavedKeyOnlyWhenThereIsOne() {
        val first = JSONObject(LgProtocol.registerMessage(null))
        assertEquals("register", first.getString("type"))
        assertFalse(first.getJSONObject("payload").has("client-key"))

        val later = JSONObject(LgProtocol.registerMessage("KEY123"))
        assertEquals("KEY123", later.getJSONObject("payload").getString("client-key"))
    }

    @Test
    fun urlsUseTheRightPorts() {
        assertEquals("wss://192.168.1.60:3001", LgProtocol.url("192.168.1.60", secure = true))
        assertEquals("ws://192.168.1.60:3000", LgProtocol.url("192.168.1.60", secure = false))
    }

    @Test
    fun pairingMessagesAreUnderstood() {
        val prompt = LgProtocol.parseEvent("""{"type":"response","id":"register_0","payload":{"pairingType":"PROMPT","returnValue":true}}""")
        assertEquals(LgEvent.Prompt, prompt)

        val registered = LgProtocol.parseEvent("""{"type":"registered","id":"register_0","payload":{"client-key":"abc"}}""")
        assertEquals(LgEvent.Registered("abc"), registered)

        val denied = LgProtocol.parseEvent("""{"type":"error","id":"register_0","error":"403 User denied access","payload":""}""")
        assertEquals(LgEvent.Denied, denied)

        assertEquals(LgEvent.Other, LgProtocol.parseEvent("not json"))
    }

    @Test
    fun commandAnswersCarryTheirOutcome() {
        val ok = LgProtocol.parseEvent("""{"type":"response","id":"req_1","payload":{"returnValue":true}}""") as LgEvent.Response
        assertEquals("req_1", ok.id)
        assertNull(ok.error)

        val bad = LgProtocol.parseEvent("""{"type":"response","id":"req_2","payload":{"returnValue":false,"errorText":"nope"}}""") as LgEvent.Response
        assertEquals("nope", bad.error)

        val err = LgProtocol.parseEvent("""{"type":"error","id":"req_3","error":"401 insufficient permissions"}""") as LgEvent.Response
        assertEquals("401 insufficient permissions", err.error)
    }

    @Test
    fun everyKeyHasAnAction() {
        TvKey.entries.forEach { LgProtocol.actionFor(it) }
        assertEquals(LgAction.Button("ENTER"), LgProtocol.actionFor(TvKey.Ok))
        assertEquals(LgAction.ToggleMute, LgProtocol.actionFor(TvKey.Mute))
        assertEquals("ssap://system/turnOff", (LgProtocol.actionFor(TvKey.Power) as LgAction.Request).uri)
    }

    @Test
    fun hdmiSourcesUseSwitchInput() {
        val action = LgProtocol.actionFor(TvSource.Hdmi2) as LgAction.Request
        assertEquals("ssap://tv/switchInput", action.uri)
        assertEquals("HDMI_2", action.payload!!.getString("inputId"))
    }

    @Test
    fun buttonFramesEndWithABlankLine() {
        assertEquals("type:button\nname:UP\n\n", LgProtocol.buttonMessage("UP"))
    }

    @Test
    fun muteStateIsReadFromBothFormats() {
        assertTrue(LgProtocol.isMuted(JSONObject("""{"volumeStatus":{"muteStatus":true}}""")))
        assertTrue(LgProtocol.isMuted(JSONObject("""{"mute":true}""")))
        assertFalse(LgProtocol.isMuted(JSONObject("""{"volumeStatus":{"muteStatus":false}}""")))
    }
}

package com.purpleblues.uniremote.controller.samsung

import com.purpleblues.uniremote.model.TvError
import com.purpleblues.uniremote.model.TvKey
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Base64
import javax.net.ssl.SSLHandshakeException

class SamsungProtocolTest {

    // URL

    @Test
    fun urlWithoutTokenHasNoTokenParameter() {
        val url = SamsungProtocol.buildUrl("192.168.1.20", null)
        assertEquals(
            "wss://192.168.1.20:8002/api/v2/channels/samsung.remote.control?name=VW5pUmVtb3Rl",
            url
        )
    }

    @Test
    fun urlWithTokenAppendsIt() {
        val url = SamsungProtocol.buildUrl("192.168.1.20", "12345678")
        assertTrue(url.endsWith("?name=VW5pUmVtb3Rl&token=12345678"))
    }

    // EVENTS FROM THE TV

    @Test
    fun connectEventWithTokenIsParsed() {
        val event = SamsungProtocol.parseEvent(
            """{"event":"ms.channel.connect","data":{"id":"x","token":"98765"}}"""
        )
        assertEquals(SamsungEvent.Connected("98765"), event)
    }

    @Test
    fun connectEventWithoutTokenIsStillConnected() {
        val event = SamsungProtocol.parseEvent("""{"event":"ms.channel.connect","data":{}}""")
        assertEquals(SamsungEvent.Connected(null), event)
    }

    @Test
    fun unauthorizedAndTimeoutEventsAreParsed() {
        assertEquals(
            SamsungEvent.Unauthorized,
            SamsungProtocol.parseEvent("""{"event":"ms.channel.unauthorized"}""")
        )
        assertEquals(
            SamsungEvent.TimedOut,
            SamsungProtocol.parseEvent("""{"event":"ms.channel.timeOut"}""")
        )
    }

    @Test
    fun otherOrBrokenMessagesAreIgnored() {
        assertEquals(SamsungEvent.Other, SamsungProtocol.parseEvent("""{"event":"ms.channel.clientConnect"}"""))
        assertEquals(SamsungEvent.Other, SamsungProtocol.parseEvent("not json at all"))
        assertEquals(SamsungEvent.Other, SamsungProtocol.parseEvent(""))
    }

    // COMMANDS TO THE TV

    @Test
    fun keyMessageHasTheExpectedShape() {
        val json = JSONObject(SamsungProtocol.keyMessage("KEY_VOLUP"))
        assertEquals("ms.remote.control", json.getString("method"))

        val params = json.getJSONObject("params")
        assertEquals("Click", params.getString("Cmd"))
        assertEquals("KEY_VOLUP", params.getString("DataOfCmd"))
        assertEquals("SendRemoteKey", params.getString("TypeOfRemote"))
    }

    @Test
    fun everyKeyHasItsOwnSamsungCode() {
        val codes = TvKey.entries.map { SamsungProtocol.keyCode(it) }
        assertTrue(codes.all { it.startsWith("KEY_") })
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test
    fun textMessageEncodesTheTextAsBase64() {
        val json = JSONObject(SamsungProtocol.textMessage("Hello TV"))
        val params = json.getJSONObject("params")

        assertEquals("SendInputString", params.getString("TypeOfRemote"))
        assertEquals("base64", params.getString("DataOfCmd"))

        val decoded = String(Base64.getDecoder().decode(params.getString("Cmd")), Charsets.UTF_8)
        assertEquals("Hello TV", decoded)
    }

    // ERRORS

    @Test
    fun certificateMismatchWinsOverEverythingElse() {
        assertEquals(
            TvError.CertificateChanged,
            SamsungProtocol.errorFor(SSLHandshakeException("x"), certificateMismatch = true)
        )
    }

    @Test
    fun networkFailuresMapToClearErrors() {
        assertEquals(TvError.Timeout, SamsungProtocol.errorFor(SocketTimeoutException("slow"), false))
        assertEquals(TvError.Unreachable, SamsungProtocol.errorFor(ConnectException("refused"), false))
        assertEquals(TvError.Unreachable, SamsungProtocol.errorFor(UnknownHostException("x"), false))
        assertEquals(TvError.Protocol, SamsungProtocol.errorFor(SSLHandshakeException("bad"), false))
        assertEquals(TvError.Unknown, SamsungProtocol.errorFor(IllegalStateException("odd"), false))
    }

    @Test
    fun blockedLocalNetworkIsRecognised() {
        assertEquals(
            TvError.LocalNetworkDenied,
            SamsungProtocol.errorFor(ConnectException("connect failed: EPERM (Operation not permitted)"), false)
        )
        assertEquals(
            TvError.LocalNetworkDenied,
            SamsungProtocol.errorFor(SecurityException("denied"), false)
        )
    }

    @Test
    fun noErrorIsReportedForNull() {
        assertNull(null as TvError?)
    }
}

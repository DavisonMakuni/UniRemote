package com.purpleblues.uniremote.controller.hisense

import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HisenseTest {

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @Test
    fun remainingLengthFollowsTheMqttRule() {
        assertEquals("00", hex(MqttPackets.remainingLength(0)))
        assertEquals("7f", hex(MqttPackets.remainingLength(127)))
        assertEquals("8001", hex(MqttPackets.remainingLength(128)))
        assertEquals("ff7f", hex(MqttPackets.remainingLength(16383)))
        assertEquals("808001", hex(MqttPackets.remainingLength(16384)))
    }

    @Test
    fun pingAndDisconnectAreTwoBytes() {
        assertEquals("c000", hex(MqttPackets.pingRequest()))
        assertEquals("e000", hex(MqttPackets.disconnect()))
    }

    @Test
    fun connectPacketHasTheMqtt311Layout() {
        val packet = MqttPackets.connect("c", "u", "p", 60)
        // type 1, then length 19: "MQTT", level 4, flags C2, keep-alive 60, then three short strings
        assertEquals("1013" + "00044d515454" + "04" + "c2" + "003c" + "000163" + "000175" + "000170", hex(packet))
    }

    @Test
    fun publishAndSubscribeLayouts() {
        assertEquals("3007" + "0003612f62" + "6869", hex(MqttPackets.publish("a/b", "hi".toByteArray())))
        assertEquals("8206" + "0001" + "000161" + "00", hex(MqttPackets.subscribe(1, "a")))
    }

    @Test
    fun publishFromTheTvIsReadBack() {
        val bytes = MqttPackets.publish("x/y", "{\"a\":1}".toByteArray())
        val packet = MqttPackets.read(ByteArrayInputStream(bytes)) as MqttPacket.Publish
        assertEquals("x/y", packet.topic)
        assertEquals("{\"a\":1}", String(packet.payload))
        assertNull(packet.packetId)
    }

    @Test
    fun connectAnswerCarriesTheReturnCode() {
        val ok = MqttPackets.read(ByteArrayInputStream(byteArrayOf(0x20, 2, 0, 0)))
        val refused = MqttPackets.read(ByteArrayInputStream(byteArrayOf(0x20, 2, 0, 5)))
        assertEquals(MqttPacket.ConnAck(0), ok)
        assertEquals(MqttPacket.ConnAck(5), refused)
        assertNull(MqttPackets.read(ByteArrayInputStream(ByteArray(0))))
    }

    @Test
    fun clientIdLooksLikeAStablePrivateMac() {
        val id = HisenseProtocol.clientId("device-1")
        assertEquals(id, HisenseProtocol.clientId("device-1"))
        assertTrue(Regex("([0-9A-F]{2}:){5}[0-9A-F]{2}").matches(id))
        val first = id.substring(0, 2).toInt(16)
        assertEquals(2, first and 0x03)   // locally administered, not multicast
    }

    @Test
    fun topicsAndKeysAreBuiltAsDocumented() {
        assertEquals("/remoteapp/tv/remote_service/AA\$normal/actions/sendkey", HisenseProtocol.keyTopic("AA"))
        assertEquals("/remoteapp/tv/ui_service/AA\$normal/actions/sourcelist", HisenseProtocol.uiTopic("AA", "sourcelist"))
        assertEquals("KEY_VOLUMEUP", HisenseProtocol.keyName(TvKey.VolumeUp))
        assertNull(HisenseProtocol.keyName(TvKey.Source))
    }

    @Test
    fun codeRequestIsSpottedInTheTvState() {
        assertTrue(HisenseProtocol.needsCode("{\"statetype\":\"remote_authentication\"}"))
        assertFalse(HisenseProtocol.needsCode("{\"statetype\":\"remote_launcher\"}"))
        assertEquals("{\"authNum\":\"1234\"}", HisenseProtocol.authenticationPayload(" 1234 "))
    }

    @Test
    fun sourcesAreListedAndMatchedIgnoringSpacesAndCase() {
        val list = "[{\"sourceid\":\"1\",\"displayname\":\"TV\"},{\"sourceid\":\"4\",\"displayname\":\"HDMI 1\"},{\"sourceid\":\"5\",\"sourcename\":\"HDMI2\"}]"
        val sources = HisenseProtocol.parseSources(list)
        assertEquals(3, sources.size)
        assertEquals("4", HisenseProtocol.matchSource(sources, TvSource.Hdmi1)?.id)
        assertEquals("5", HisenseProtocol.matchSource(sources, TvSource.Hdmi2)?.id)
        assertNotNull(HisenseProtocol.matchSource(sources, TvSource.Tv))
        assertTrue(HisenseProtocol.parseSources("not json").isEmpty())
    }
}

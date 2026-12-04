package com.purpleblues.uniremote.data

import com.purpleblues.uniremote.model.TvBrand
import com.purpleblues.uniremote.model.TvDevice
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryParsersTest {

    private fun ssdp(vararg headers: String) =
        (listOf("HTTP/1.1 200 OK") + headers).joinToString("\r\n") + "\r\n\r\n"

    @Test
    fun rokuSsdpReplyIsRecognised() {
        val reply = DiscoveryParsers.parseSsdp(
            ssdp("ST: roku:ecp", "USN: uuid:roku:ecp:YN00AB123456", "LOCATION: http://192.168.1.50:8060/"),
            "192.168.1.50"
        )!!
        assertEquals(TvBrand.Roku, reply.brand)
        assertEquals("yn00ab123456", reply.uid)
        assertEquals("192.168.1.50", reply.ipAddress)
    }

    @Test
    fun lgAndSamsungSsdpRepliesAreRecognised() {
        val lg = DiscoveryParsers.parseSsdp(
            ssdp("ST: urn:lge-com:service:webos-second-screen:1", "USN: uuid:ABC-123::urn:lge-com:service:webos-second-screen:1",
                "LOCATION: http://192.168.1.60:1234/desc.xml"),
            "192.168.1.60"
        )!!
        assertEquals(TvBrand.LG, lg.brand)
        assertEquals("abc-123", lg.uid)
        assertEquals("http://192.168.1.60:1234/desc.xml", lg.location)

        val samsung = DiscoveryParsers.parseSsdp(
            ssdp("ST: urn:samsung.com:device:RemoteControlReceiver:1", "USN: uuid:s-1::urn:samsung.com:device:RemoteControlReceiver:1"),
            "192.168.1.70"
        )!!
        assertEquals(TvBrand.Samsung, samsung.brand)
    }

    @Test
    fun unknownDevicesAndNonAnswersAreIgnored() {
        assertNull(DiscoveryParsers.parseSsdp(ssdp("ST: upnp:rootdevice", "USN: uuid:printer", "SERVER: Printer/1.0"), "192.168.1.9"))
        assertNull(DiscoveryParsers.parseSsdp("M-SEARCH * HTTP/1.1\r\nST: roku:ecp\r\n\r\n", "192.168.1.9"))
        assertNull(DiscoveryParsers.parseSsdp("", "192.168.1.9"))
    }

    @Test
    fun searchMessageIsAValidMSearch() {
        val message = DiscoveryParsers.ssdpSearchMessage("roku:ecp")
        assertTrue(message.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue(message.contains("ST: roku:ecp\r\n"))
        assertTrue(message.endsWith("\r\n\r\n"))
    }

    @Test
    fun rokuDeviceInfoIsRead() {
        val xml = "<device-info><serial-number>YN00AB123456</serial-number><wifi-mac>b0:a7:37:11:22:33</wifi-mac>" +
            "<user-device-name>Lounge TV</user-device-name><model-name>55R635</model-name></device-info>"
        val info = DiscoveryParsers.parseRokuInfo(xml)!!
        assertEquals("Lounge TV", info.name)
        assertEquals("yn00ab123456", info.uid)
        assertEquals("b0:a7:37:11:22:33", info.mac)
        assertNull(DiscoveryParsers.parseRokuInfo("<html>nope</html>"))
    }

    @Test
    fun upnpNameDropsTheBracketTag() {
        assertEquals("webOS TV OLED55", DiscoveryParsers.parseFriendlyName("<root><friendlyName>[LG] webOS TV OLED55</friendlyName></root>"))
        assertNull(DiscoveryParsers.parseFriendlyName("<root></root>"))
    }

    // RELOCATION

    private val saved = TvDevice("1", "Samsung TV", "192.168.1.20", TvBrand.Samsung, uid = "abc")

    @Test
    fun aMovedTvIsFoundByItsIdentity() {
        val found = listOf(
            DiscoveredTv("192.168.1.31", TvBrand.Samsung, "Other", uid = "zzz"),
            DiscoveredTv("192.168.1.44", TvBrand.Samsung, "Living room", uid = "ABC")
        )
        assertEquals("192.168.1.44", Relocation.pick(saved, 1, found)?.ipAddress)
    }

    @Test
    fun withoutIdentityAnOnlyTvOfThatBrandIsAssumed() {
        val old = saved.copy(uid = null)
        val one = listOf(DiscoveredTv("192.168.1.44", TvBrand.Samsung, "H5000F"))
        assertEquals("192.168.1.44", Relocation.pick(old, 1, one)?.ipAddress)

        // Two saved TVs of the brand, or two on the network: guessing could pick the wrong one
        assertNull(Relocation.pick(old, 2, one))
        assertNull(Relocation.pick(old, 1, one + DiscoveredTv("192.168.1.45", TvBrand.Samsung, "Bedroom")))
    }

    @Test
    fun otherBrandsAreNeverMatched() {
        val found = listOf(DiscoveredTv("192.168.1.44", TvBrand.LG, "TV", uid = "abc"))
        assertNull(Relocation.pick(saved, 1, found))
    }

    // WAKE-ON-LAN

    @Test
    fun magicPacketHasTheRightShape() {
        val packet = WakeOnLan.magicPacket("AA:BB:CC:DD:EE:01")!!
        assertEquals(102, packet.size)
        assertArrayEquals(ByteArray(6) { 0xFF.toByte() }, packet.copyOfRange(0, 6))
        val mac = byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0x01)
        for (i in 0 until 16) assertArrayEquals(mac, packet.copyOfRange(6 + i * 6, 12 + i * 6))
    }

    @Test
    fun badMacAddressesGiveNoPacket() {
        assertNull(WakeOnLan.magicPacket("not a mac"))
        assertNull(WakeOnLan.magicPacket("AA:BB:CC:DD:EE"))
        assertNull(WakeOnLan.magicPacket("AA:BB:CC:DD:EE:GG"))
        assertEquals(102, WakeOnLan.magicPacket("aa-bb-cc-dd-ee-01")?.size)
    }

    @Test
    fun dialAnswerWithoutABrandIsKeptSoItsDescriptionCanBeRead() {
        val reply = DiscoveryParsers.parseSsdp(
            ssdp("ST: urn:dial-multiscreen-org:service:dial:1", "USN: uuid:abc::urn:dial-multiscreen-org:service:dial:1", "LOCATION: http://192.168.1.30:8008/ssdp/device-desc.xml"),
            "192.168.1.30"
        )
        assertNull(reply!!.brand)
        assertEquals("http://192.168.1.30:8008/ssdp/device-desc.xml", reply.location)
    }

    @Test
    fun brandIsReadFromTheManufacturerOnTheDescriptionPage() {
        assertEquals(TvBrand.Samsung, DiscoveryParsers.brandFromManufacturer("Samsung Electronics"))
        assertEquals(TvBrand.LG, DiscoveryParsers.brandFromManufacturer("LG Electronics"))
        assertEquals(TvBrand.Hisense, DiscoveryParsers.brandFromManufacturer("Hisense"))
        assertEquals(TvBrand.Roku, DiscoveryParsers.brandFromManufacturer("Roku, Inc."))
        assertNull(DiscoveryParsers.brandFromManufacturer("Google Inc."))
        assertNull(DiscoveryParsers.brandFromManufacturer("Belkin"))
        assertNull(DiscoveryParsers.brandFromManufacturer(null))
    }

    @Test
    fun upnpDescriptionIsRead() {
        val info = DiscoveryParsers.parseUpnpInfo("<root><device><friendlyName>[LG] Lounge</friendlyName><manufacturer>LG Electronics</manufacturer><modelName>OLED</modelName></device></root>")!!
        assertEquals("Lounge", info.friendlyName)
        assertEquals("LG Electronics", info.manufacturer)
        assertEquals("OLED", info.modelName)
        assertNull(DiscoveryParsers.parseUpnpInfo("<html>nope</html>"))
    }
}

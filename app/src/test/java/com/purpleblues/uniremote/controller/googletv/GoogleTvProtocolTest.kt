package com.purpleblues.uniremote.controller.googletv

import com.purpleblues.uniremote.model.TvKey
import java.io.ByteArrayInputStream
import java.math.BigInteger
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleTvProtocolTest {

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @Test
    fun varintsUseSevenBitGroups() {
        assertEquals("00", hex(ProtoWire.varint(0)))
        assertEquals("7f", hex(ProtoWire.varint(127)))
        assertEquals("8001", hex(ProtoWire.varint(128)))
        assertEquals("ac02", hex(ProtoWire.varint(300)))
    }

    @Test
    fun messageRoundTripsThroughWriterAndParser() {
        val bytes = ProtoWire.message {
            int(1, 2)
            string(2, "hi")
            message(3) { int(1, 622) }
        }
        val fields = ProtoWire.parse(bytes)
        assertEquals(3, fields.size)
        assertEquals(2L, fields[0].varint)
        assertEquals("hi", String(fields[1].bytes!!))
        assertEquals(622L, ProtoWire.parse(fields[2].bytes!!).single().varint)
    }

    @Test
    fun truncatedMessageParsesToNothingInsteadOfCrashing() {
        assertTrue(ProtoWire.parse(byteArrayOf(0x12, 0x05, 0x41)).isEmpty())
    }

    @Test
    fun framedMessageIsReadBackFromAStream() {
        val message = ProtoWire.message { int(1, 7) }
        val read = ProtoWire.readFrame(ByteArrayInputStream(ProtoWire.frame(message)))
        assertArrayEquals(message, read)
        assertNull(ProtoWire.readFrame(ByteArrayInputStream(ByteArray(0))))
    }

    @Test
    fun pairingRequestHasTheExpectedBytes() {
        // version 2, status 200, request { service "atvremote", client "UniRemote" }
        val framed = GoogleTvProtocol.pairingRequest("UniRemote")
        val body = ProtoWire.readFrame(ByteArrayInputStream(framed))!!
        val fields = ProtoWire.parse(body)
        assertEquals(2L, fields[0].varint)
        assertEquals(200L, fields[1].varint)
        assertEquals(10, fields[2].number)
        val request = ProtoWire.parse(fields[2].bytes!!)
        assertEquals("atvremote", String(request[0].bytes!!))
        assertEquals("UniRemote", String(request[1].bytes!!))
    }

    @Test
    fun pairingReplyIsRecognised() {
        val ack = ProtoWire.message { int(1, 2); int(2, 200); message(11) { string(1, "TV") } }
        val reply = GoogleTvProtocol.parsePairing(ack)
        assertEquals(PairingStep.RequestAck, reply.step)
        assertEquals(200, reply.status)
    }

    @Test
    fun pairingSecretMatchesAnIndependentCalculation() {
        // Expected value worked out separately with Python's hashlib.
        val client = BigInteger("c1" + "11".repeat(255), 16)
        val server = BigInteger("d2" + "22".repeat(255), 16)
        val secret = GoogleTvProtocol.pairingSecret(client, BigInteger.valueOf(65537), server, BigInteger.valueOf(65537), "82A1B2")
        assertEquals("8270c4174addde280aa97c1c9ea4c4af1dba0ca49b0582c520c56205eecce0b1", hex(secret!!))
    }

    @Test
    fun codeWithWrongCheckByteOrShapeIsRejected() {
        val n = BigInteger("c1" + "11".repeat(255), 16)
        val e = BigInteger.valueOf(65537)
        assertNull(GoogleTvProtocol.pairingSecret(n, e, n, e, "83A1B2"))   // wrong first byte
        assertNull(GoogleTvProtocol.pairingSecret(n, e, n, e, "82A1"))     // too short
        assertNull(GoogleTvProtocol.pairingSecret(n, e, n, e, "82A1BZ"))   // not hex
    }

    @Test
    fun unsignedDropsTheSignByte() {
        assertEquals("010001", hex(GoogleTvProtocol.unsigned(BigInteger.valueOf(65537))))
        assertEquals("80", hex(GoogleTvProtocol.unsigned(BigInteger.valueOf(128))))
    }

    @Test
    fun keyPressIsAShortPressWithTheAndroidKeyCode() {
        val body = ProtoWire.readFrame(ByteArrayInputStream(GoogleTvProtocol.keyInject(GoogleTvProtocol.keyCode(TvKey.VolumeUp))))!!
        val inject = ProtoWire.parse(ProtoWire.parse(body).single { it.number == 10 }.bytes!!)
        assertEquals(24L, inject[0].varint)
        assertEquals(3L, inject[1].varint)
    }

    @Test
    fun remoteEventsAreRecognised() {
        assertEquals(RemoteEvent.Configure, GoogleTvProtocol.parseRemote(ProtoWire.message { message(1) { int(1, 622) } }))
        assertEquals(RemoteEvent.SetActive, GoogleTvProtocol.parseRemote(ProtoWire.message { message(2) { int(1, 622) } }))
        assertEquals(RemoteEvent.Ping(5), GoogleTvProtocol.parseRemote(ProtoWire.message { message(8) { int(1, 5) } }))
        assertEquals(RemoteEvent.Other, GoogleTvProtocol.parseRemote(ByteArray(0)))
    }

    @Test
    fun everyKeyHasACode() {
        TvKey.entries.forEach { GoogleTvProtocol.keyCode(it) }
    }
}

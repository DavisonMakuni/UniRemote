package com.purpleblues.uniremote.controller.hisense

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** One packet received from the TV's MQTT service. */
internal sealed interface MqttPacket {
    data class ConnAck(val returnCode: Int) : MqttPacket
    data class Publish(val topic: String, val payload: ByteArray, val packetId: Int?) : MqttPacket
    data object PingResponse : MqttPacket
    data object Other : MqttPacket
}

/**
 * The small part of MQTT 3.1.1 that talking to a Hisense (VIDAA) TV needs: connect, subscribe,
 * publish and keep-alive. Everything is "at most once" (QoS 0), so there are no acknowledgements
 * to track, apart from answering the TV if it asks for one.
 */
internal object MqttPackets {

    private fun text(out: ByteArrayOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.write(bytes.size shr 8)
        out.write(bytes.size and 0xFF)
        out.write(bytes)
    }

    fun remainingLength(length: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var x = length
        do {
            var digit = x % 128
            x /= 128
            if (x > 0) digit = digit or 0x80
            out.write(digit)
        } while (x > 0)
        return out.toByteArray()
    }

    private fun packet(firstByte: Int, body: ByteArray): ByteArray =
        byteArrayOf(firstByte.toByte()) + remainingLength(body.size) + body

    fun connect(clientId: String, username: String, password: String, keepAliveSeconds: Int): ByteArray {
        val body = ByteArrayOutputStream()
        text(body, "MQTT")
        body.write(4)                  // protocol level 3.1.1
        body.write(0xC2)               // username, password, clean session
        body.write(keepAliveSeconds shr 8)
        body.write(keepAliveSeconds and 0xFF)
        text(body, clientId)
        text(body, username)
        text(body, password)
        return packet(0x10, body.toByteArray())
    }

    fun subscribe(packetId: Int, topic: String): ByteArray {
        val body = ByteArrayOutputStream()
        body.write(packetId shr 8)
        body.write(packetId and 0xFF)
        text(body, topic)
        body.write(0)                  // QoS 0
        return packet(0x82, body.toByteArray())
    }

    fun publish(topic: String, payload: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        text(body, topic)
        body.write(payload)
        return packet(0x30, body.toByteArray())
    }

    fun pingRequest(): ByteArray = byteArrayOf(0xC0.toByte(), 0)

    fun disconnect(): ByteArray = byteArrayOf(0xE0.toByte(), 0)

    fun publishAck(packetId: Int): ByteArray =
        byteArrayOf(0x40, 2, (packetId shr 8).toByte(), (packetId and 0xFF).toByte())

    /** Reads one packet. Returns null if the connection ended cleanly. */
    @Throws(IOException::class)
    fun read(input: InputStream): MqttPacket? {
        val first = input.read()
        if (first < 0) return null

        var length = 0
        var multiplier = 1
        while (true) {
            val b = input.read()
            if (b < 0) return null
            length += (b and 0x7F) * multiplier
            if (b and 0x80 == 0) break
            multiplier *= 128
            if (multiplier > 128 * 128 * 128) throw IOException("Bad packet length")
        }
        if (length > MAX_PACKET) throw IOException("Packet too large")

        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) return null
            read += n
        }
        return parse(first, body)
    }

    fun parse(firstByte: Int, body: ByteArray): MqttPacket {
        return when (firstByte shr 4) {
            2 -> MqttPacket.ConnAck(if (body.size >= 2) body[1].toInt() and 0xFF else -1)
            13 -> MqttPacket.PingResponse
            3 -> {
                if (body.size < 2) return MqttPacket.Other
                val topicLength = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                if (2 + topicLength > body.size) return MqttPacket.Other
                val topic = String(body, 2, topicLength, Charsets.UTF_8)
                var pos = 2 + topicLength
                var packetId: Int? = null
                if ((firstByte shr 1) and 3 > 0) {
                    if (pos + 2 > body.size) return MqttPacket.Other
                    packetId = ((body[pos].toInt() and 0xFF) shl 8) or (body[pos + 1].toInt() and 0xFF)
                    pos += 2
                }
                MqttPacket.Publish(topic, body.copyOfRange(pos, body.size), packetId)
            }
            else -> MqttPacket.Other
        }
    }

    private const val MAX_PACKET = 1 shl 20
}

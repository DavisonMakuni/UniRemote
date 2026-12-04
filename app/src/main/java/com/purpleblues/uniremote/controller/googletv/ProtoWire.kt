package com.purpleblues.uniremote.controller.googletv

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * The few bits of Protocol Buffers that the Google TV remote protocol needs, written by hand so
 * the app doesn't need the protobuf library. Only integers, text and nested messages are used.
 */
internal object ProtoWire {

    /** One field read from a message. Exactly one of [number] values is set: [varint] or [bytes]. */
    class Field(val number: Int, val varint: Long?, val bytes: ByteArray?)

    class Writer {
        private val out = ByteArrayOutputStream()

        fun int(field: Int, value: Long): Writer {
            out.write(varint((field.toLong() shl 3) or 0))
            out.write(varint(value))
            return this
        }

        fun int(field: Int, value: Int): Writer = int(field, value.toLong())

        fun bytes(field: Int, value: ByteArray): Writer {
            out.write(varint((field.toLong() shl 3) or 2))
            out.write(varint(value.size.toLong()))
            out.write(value)
            return this
        }

        fun string(field: Int, value: String): Writer = bytes(field, value.toByteArray(Charsets.UTF_8))

        fun message(field: Int, build: Writer.() -> Unit): Writer = bytes(field, Writer().apply(build).toByteArray())

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    fun message(build: Writer.() -> Unit): ByteArray = Writer().apply(build).toByteArray()

    fun varint(value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var v = value
        while (v and 0x7FL.inv() != 0L) {
            out.write(((v and 0x7F) or 0x80).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
        return out.toByteArray()
    }

    /** A message preceded by its length, which is how both TV services separate messages on the wire. */
    fun frame(message: ByteArray): ByteArray = varint(message.size.toLong()) + message

    /** Reads the fields of one message. Returns an empty list if the bytes aren't a valid message. */
    fun parse(data: ByteArray): List<Field> {
        val fields = mutableListOf<Field>()
        var pos = 0

        fun readVarint(): Long? {
            var result = 0L
            var shift = 0
            while (pos < data.size && shift < 64) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
            }
            return null
        }

        while (pos < data.size) {
            val key = readVarint() ?: return emptyList()
            val number = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> fields += Field(number, readVarint() ?: return emptyList(), null)
                1 -> { if (pos + 8 > data.size) return emptyList(); pos += 8 }
                2 -> {
                    val length = (readVarint() ?: return emptyList()).toInt()
                    if (length < 0 || pos + length > data.size) return emptyList()
                    fields += Field(number, null, data.copyOfRange(pos, pos + length))
                    pos += length
                }
                5 -> { if (pos + 4 > data.size) return emptyList(); pos += 4 }
                else -> return emptyList()
            }
        }
        return fields
    }

    /** Reads one length-prefixed message from a stream. Returns null if the stream ended cleanly. */
    @Throws(IOException::class)
    fun readFrame(input: InputStream, maxSize: Int = 1 shl 20): ByteArray? {
        var length = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) return null
            length = length or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift > 28) throw IOException("Bad message length")
        }
        if (length < 0 || length > maxSize) throw IOException("Message too large")

        val data = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(data, read, length - read)
            if (n < 0) return null
            read += n
        }
        return data
    }
}

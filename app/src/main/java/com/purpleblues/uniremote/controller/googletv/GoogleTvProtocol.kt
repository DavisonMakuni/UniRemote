package com.purpleblues.uniremote.controller.googletv

import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import java.math.BigInteger
import java.security.MessageDigest

/** What the TV said during pairing. */
internal enum class PairingStep { RequestAck, Option, ConfigurationAck, SecretAck, Other }

internal class PairingReply(val status: Int, val step: PairingStep)

/** What the TV said while the remote is connected. */
internal sealed interface RemoteEvent {
    data object Configure : RemoteEvent
    data object SetActive : RemoteEvent
    data class Ping(val value: Long) : RemoteEvent
    data object Error : RemoteEvent
    data object Other : RemoteEvent
}

/**
 * Message building and reading for the Android TV Remote service (version 2), the one the
 * Google TV phone app uses. Port 6467 is for pairing and port 6466 is for the remote itself.
 * Both use TLS with a certificate that this app creates for itself.
 *
 * The message layouts come from the community's documentation of this protocol, not from a
 * public specification from Google. NOT YET TESTED on a real TV.
 */
internal object GoogleTvProtocol {

    const val PAIRING_PORT = 6467
    const val REMOTE_PORT = 6466

    private const val PROTOCOL_VERSION = 2
    private const val STATUS_OK = 200

    /** The kind of code the TV shows: 6 characters, 0-9 and A-F. */
    private const val ENCODING_HEXADECIMAL = 3
    private const val CODE_LENGTH = 6
    private const val ROLE_INPUT = 1

    /** The feature number both sides announce. This is the value the Google TV app itself uses. */
    private const val FEATURES = 622L

    private const val DIRECTION_SHORT = 3

    // PAIRING (messages we send)

    private fun pairing(build: ProtoWire.Writer.() -> Unit): ByteArray = ProtoWire.frame(
        ProtoWire.message {
            int(1, PROTOCOL_VERSION)
            int(2, STATUS_OK)
            build()
        }
    )

    fun pairingRequest(clientName: String): ByteArray = pairing {
        message(10) {
            string(1, "atvremote")
            string(2, clientName)
        }
    }

    fun pairingOption(): ByteArray = pairing {
        message(20) {
            message(1) {
                int(1, ENCODING_HEXADECIMAL)
                int(2, CODE_LENGTH)
            }
            int(3, ROLE_INPUT)
        }
    }

    fun pairingConfiguration(): ByteArray = pairing {
        message(30) {
            message(1) {
                int(1, ENCODING_HEXADECIMAL)
                int(2, CODE_LENGTH)
            }
            int(2, ROLE_INPUT)
        }
    }

    fun pairingSecret(secret: ByteArray): ByteArray = pairing {
        message(40) { bytes(1, secret) }
    }

    // PAIRING (messages we read)

    fun parsePairing(message: ByteArray): PairingReply {
        var status = 0
        var step = PairingStep.Other
        for (field in ProtoWire.parse(message)) {
            when (field.number) {
                2 -> status = field.varint?.toInt() ?: 0
                11 -> step = PairingStep.RequestAck
                20 -> step = PairingStep.Option
                31 -> step = PairingStep.ConfigurationAck
                41 -> step = PairingStep.SecretAck
            }
        }
        return PairingReply(status, step)
    }

    /**
     * Turns the code shown on the TV into the answer the TV expects: a SHA-256 over both
     * public keys and the last two bytes of the code. The first byte of the code is a check
     * value, so a mistyped code is spotted here without asking the TV. Returns null for a bad code.
     */
    fun pairingSecret(
        clientModulus: BigInteger,
        clientExponent: BigInteger,
        serverModulus: BigInteger,
        serverExponent: BigInteger,
        code: String
    ): ByteArray? {
        val clean = code.trim()
        if (clean.length != CODE_LENGTH || !clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null

        val codeBytes = ByteArray(3) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(unsigned(clientModulus))
            update(unsigned(clientExponent))
            update(unsigned(serverModulus))
            update(unsigned(serverExponent))
            update(codeBytes, 1, 2)
        }.digest()

        return if (digest[0] == codeBytes[0]) digest else null
    }

    /** Big-endian bytes with no leading zero. */
    fun unsigned(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }

    // REMOTE (messages we send)

    private fun remote(build: ProtoWire.Writer.() -> Unit): ByteArray =
        ProtoWire.frame(ProtoWire.message(build))

    fun remoteConfigure(): ByteArray = remote {
        message(1) {
            int(1, FEATURES)
            message(2) {
                string(1, "UniRemote")
                string(2, "UniRemote")
                int(3, 1)
                string(4, "1")
                string(5, "com.purpleblues.uniremote")
                string(6, "1.0.0")
            }
        }
    }

    fun remoteSetActive(): ByteArray = remote { message(2) { int(1, FEATURES) } }

    fun pingResponse(value: Long): ByteArray = remote { message(9) { int(1, value) } }

    fun keyInject(androidKeyCode: Int): ByteArray = remote {
        message(10) {
            int(1, androidKeyCode)
            int(2, DIRECTION_SHORT)
        }
    }

    // REMOTE (messages we read)

    fun parseRemote(message: ByteArray): RemoteEvent {
        val field = ProtoWire.parse(message).firstOrNull() ?: return RemoteEvent.Other
        return when (field.number) {
            1 -> RemoteEvent.Configure
            2 -> RemoteEvent.SetActive
            3 -> RemoteEvent.Error
            8 -> {
                val value = field.bytes?.let { ProtoWire.parse(it).firstOrNull { f -> f.number == 1 }?.varint } ?: 0L
                RemoteEvent.Ping(value)
            }
            else -> RemoteEvent.Other
        }
    }

    // KEYS (Android key codes)

    fun keyCode(key: TvKey): Int = when (key) {
        TvKey.Power -> 26
        TvKey.VolumeUp -> 24
        TvKey.VolumeDown -> 25
        TvKey.Mute -> 164
        TvKey.ChannelUp -> 166
        TvKey.ChannelDown -> 167
        TvKey.Up -> 19
        TvKey.Down -> 20
        TvKey.Left -> 21
        TvKey.Right -> 22
        TvKey.Ok -> 23
        TvKey.Back -> 4
        TvKey.Home -> 3
        TvKey.Menu -> 82
        TvKey.Play -> 126
        TvKey.Pause -> 127
        TvKey.Stop -> 86
        TvKey.Rewind -> 89
        TvKey.FastForward -> 90
        TvKey.Source -> 178
    }

    /** Android has a key for each input. Not every TV maker honours all of them. */
    fun sourceKeyCode(source: TvSource): Int = when (source) {
        TvSource.Tv -> 170
        TvSource.Hdmi1 -> 243
        TvSource.Hdmi2 -> 244
    }
}

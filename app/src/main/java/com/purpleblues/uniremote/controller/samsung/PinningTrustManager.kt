package com.purpleblues.uniremote.controller.samsung

import android.annotation.SuppressLint
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/**
 * Samsung TVs use a self-signed certificate, so the normal "trusted authority"
 * check cannot work. Instead of switching security off, this trusts ONE specific
 * certificate per TV ("trust on first use"):
 *
 *  - First pairing: no certificate is saved yet, so the TV's certificate is
 *    accepted and its fingerprint is remembered (only after pairing succeeds).
 *  - Every later connection: the TV must present the same certificate,
 *    otherwise the connection is refused.
 *
 * A new instance is created for each connection attempt to one TV.
 */
@SuppressLint("CustomX509TrustManager")
class PinningTrustManager(private val pinnedFingerprint: String?) : X509TrustManager {

    /** The fingerprint the TV presented on this connection. */
    @Volatile
    var seenFingerprint: String? = null
        private set

    /** True if the TV presented a different certificate than the one we saved. */
    @Volatile
    var mismatch: Boolean = false
        private set

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        throw CertificateException("Client certificates are not used")
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val certificate = chain?.firstOrNull()
            ?: throw CertificateException("The TV sent no certificate")

        val fingerprint = fingerprintOf(certificate.encoded)
        seenFingerprint = fingerprint

        if (pinnedFingerprint != null && !pinnedFingerprint.equals(fingerprint, ignoreCase = true)) {
            mismatch = true
            throw CertificateException("The TV's certificate does not match the saved one")
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

    companion object {
        /** SHA-256 of the certificate bytes, as uppercase hex with no separators. */
        fun fingerprintOf(certificateBytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256")
                .digest(certificateBytes)
                .joinToString("") { "%02X".format(it.toInt() and 0xFF) }
    }
}

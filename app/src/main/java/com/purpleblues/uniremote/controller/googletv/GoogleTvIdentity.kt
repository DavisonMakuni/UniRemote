package com.purpleblues.uniremote.controller.googletv

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.interfaces.RSAPublicKey
import java.util.Date
import javax.net.ssl.KeyManager
import javax.net.ssl.KeyManagerFactory
import javax.security.auth.x500.X500Principal

/**
 * The certificate this app shows to Google TVs. It is created once and kept in the phone's
 * hardware-backed key store, so the private key can never be copied out of the phone.
 * The TV remembers this certificate after pairing, which is how it knows the app again.
 */
internal object GoogleTvIdentity {

    private const val ALIAS = "uniremote_googletv_client"
    private const val KEY_STORE = "AndroidKeyStore"
    private const val TEN_YEARS_MS = 10L * 365 * 24 * 60 * 60 * 1000

    private fun keyStore(): KeyStore = KeyStore.getInstance(KEY_STORE).apply { load(null) }

    @Synchronized
    private fun ensureKey(): KeyStore {
        val store = keyStore()
        if (!store.containsAlias(ALIAS)) {
            val now = System.currentTimeMillis()
            val spec = KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setKeySize(2048)
                .setDigests(
                    KeyProperties.DIGEST_NONE,
                    KeyProperties.DIGEST_SHA1,
                    KeyProperties.DIGEST_SHA256,
                    KeyProperties.DIGEST_SHA384,
                    KeyProperties.DIGEST_SHA512
                )
                .setSignaturePaddings(
                    KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                    KeyProperties.SIGNATURE_PADDING_RSA_PSS
                )
                .setCertificateSubject(X500Principal("CN=UniRemote"))
                .setCertificateSerialNumber(BigInteger.valueOf(now))
                .setCertificateNotBefore(Date(now - 24 * 60 * 60 * 1000))
                .setCertificateNotAfter(Date(now + TEN_YEARS_MS))
                .build()

            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KEY_STORE).run {
                initialize(spec)
                generateKeyPair()
            }
        }
        return store
    }

    /** Lets a TLS connection present the certificate. */
    fun keyManagers(): Array<KeyManager> {
        val factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        factory.init(ensureKey(), null)
        return factory.keyManagers
    }

    /** The public half, which goes into the pairing code check. */
    fun publicKey(): RSAPublicKey =
        ensureKey().getCertificate(ALIAS).publicKey as RSAPublicKey
}

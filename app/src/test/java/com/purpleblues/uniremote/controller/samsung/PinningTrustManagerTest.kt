package com.purpleblues.uniremote.controller.samsung

import org.junit.Assert.assertEquals
import org.junit.Test

class PinningTrustManagerTest {

    @Test
    fun fingerprintIsUppercaseSha256Hex() {
        // The official SHA-256 test value for the text "abc"
        val fingerprint = PinningTrustManager.fingerprintOf("abc".toByteArray(Charsets.UTF_8))
        assertEquals(
            "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD",
            fingerprint
        )
    }

    @Test
    fun newManagerStartsWithNothingSeen() {
        val manager = PinningTrustManager(pinnedFingerprint = null)
        assertEquals(null, manager.seenFingerprint)
        assertEquals(false, manager.mismatch)
    }
}

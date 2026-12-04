package com.purpleblues.uniremote.data

import com.purpleblues.uniremote.model.TvBrand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvDiscoveryTest {

    @Test
    fun samsungIsRecognisedByItsSecurePort() {
        assertEquals(TvBrand.Samsung, TvDiscovery.classify(setOf(8002)))
        assertEquals(TvBrand.Samsung, TvDiscovery.classify(setOf(8002, 3000)))
    }

    @Test
    fun otherBrandsAreRecognisedByTheirPorts() {
        assertEquals(TvBrand.LG, TvDiscovery.classify(setOf(3000, 3001)))
        assertEquals(TvBrand.Roku, TvDiscovery.classify(setOf(8060)))
        assertEquals(TvBrand.GoogleTv, TvDiscovery.classify(setOf(6466, 6467)))
        assertEquals(TvBrand.Hisense, TvDiscovery.classify(setOf(36669)))
    }

    @Test
    fun aSinglePortThatManyProgramsUseIsNotEnough() {
        assertNull(TvDiscovery.classify(setOf(3000)))
        assertNull(TvDiscovery.classify(setOf(6466)))
        assertNull(TvDiscovery.classify(emptySet()))
    }

    @Test
    fun samsungLgAndRokuAreSupported() {
        assertTrue(TvBrand.Samsung.supported)
        assertTrue(TvBrand.LG.supported)
        assertTrue(TvBrand.Roku.supported)
        assertTrue(TvBrand.GoogleTv.supported)
        assertTrue(TvBrand.Hisense.supported)
    }

    @Test
    fun savedBrandIdsStillLoad() {
        assertEquals(TvBrand.Samsung, TvBrand.fromId("samsung"))
        assertNull(TvBrand.fromId("nonsense"))
    }
}

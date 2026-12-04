package com.purpleblues.uniremote.controller.samsung

import com.purpleblues.uniremote.model.TvSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SamsungSourceTest {

    @Test
    fun tvUsesOneDirectKey() {
        assertEquals(listOf("KEY_TV"), SamsungProtocol.sourceKeys(TvSource.Tv))
    }

    @Test
    fun hdmiOpensTheMenuThenMovesThenConfirms() {
        val keys = SamsungProtocol.sourceKeys(TvSource.Hdmi2)

        assertEquals("KEY_SOURCE", keys.first())
        assertEquals("KEY_ENTER", keys.last())

        val lefts = keys.count { it == "KEY_LEFT" }
        val rights = keys.count { it == "KEY_RIGHT" }
        assertEquals(SamsungProtocol.SOURCE_MENU_LEFT_PRESSES, lefts)
        assertEquals(1, rights)

        // All lefts come before all rights
        assertEquals(keys.lastIndexOf("KEY_LEFT") < keys.indexOf("KEY_RIGHT"), true)
    }

    @Test
    fun laterHdmiInputsNeedMoreRightPresses() {
        val rights = listOf(TvSource.Hdmi1, TvSource.Hdmi2)
            .map { source -> SamsungProtocol.sourceKeys(source).count { it == "KEY_RIGHT" } }

        assertEquals(listOf(0, 1), rights)
    }

    @Test
    fun displayNamesMapBackToSources() {
        assertEquals(TvSource.Hdmi1, TvSource.fromDisplayName("HDMI 1"))
        assertEquals(TvSource.Tv, TvSource.fromDisplayName("TV"))
        assertNull(TvSource.fromDisplayName("Unknown"))
    }
}

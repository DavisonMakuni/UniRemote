package com.purpleblues.uniremote.controller.roku

import com.purpleblues.uniremote.model.TvKey
import com.purpleblues.uniremote.model.TvSource
import org.junit.Assert.assertEquals
import org.junit.Test

class RokuProtocolTest {

    @Test
    fun urlsPointAtThePort8060Interface() {
        assertEquals("http://192.168.1.50:8060/keypress/Home", RokuProtocol.keyUrl("192.168.1.50", "Home"))
        assertEquals("http://192.168.1.50:8060/query/device-info", RokuProtocol.deviceInfoUrl("192.168.1.50"))
    }

    @Test
    fun everyKeyIsMappedExceptTheOnesRokuLacks() {
        val missing = TvKey.entries.filter { RokuProtocol.keyName(it) == null }
        assertEquals(setOf(TvKey.Stop, TvKey.Source), missing.toSet())
        assertEquals("Select", RokuProtocol.keyName(TvKey.Ok))
        assertEquals("VolumeMute", RokuProtocol.keyName(TvKey.Mute))
    }

    @Test
    fun sourcesMapToInputKeys() {
        assertEquals("InputHDMI2", RokuProtocol.sourceKey(TvSource.Hdmi2))
        assertEquals("InputTuner", RokuProtocol.sourceKey(TvSource.Tv))
    }

    @Test
    fun typedCharactersAreEncoded() {
        assertEquals("Lit_a", RokuProtocol.literalKey('a'))
        assertEquals("Lit_%20", RokuProtocol.literalKey(' '))
        assertEquals("Lit_%2B", RokuProtocol.literalKey('+'))
        assertEquals("Lit_%C3%A9", RokuProtocol.literalKey('é'))
    }
}

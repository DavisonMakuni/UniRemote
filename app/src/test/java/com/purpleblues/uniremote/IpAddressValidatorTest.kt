package com.purpleblues.uniremote

import com.purpleblues.uniremote.data.IpAddressValidator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpAddressValidatorTest {

    @Test
    fun acceptsTypicalHomeAddresses() {
        assertTrue(IpAddressValidator.isValidIpv4("192.168.1.20"))
        assertTrue(IpAddressValidator.isValidIpv4("10.0.0.5"))
        assertTrue(IpAddressValidator.isValidIpv4("172.16.254.1"))
    }

    @Test
    fun ignoresSurroundingSpaces() {
        assertTrue(IpAddressValidator.isValidIpv4("  192.168.1.20 "))
    }

    @Test
    fun rejectsWrongNumberOfParts() {
        assertFalse(IpAddressValidator.isValidIpv4("192.168.1"))
        assertFalse(IpAddressValidator.isValidIpv4("192.168.1.20.5"))
        assertFalse(IpAddressValidator.isValidIpv4(""))
    }

    @Test
    fun rejectsNumbersOutOfRange() {
        assertFalse(IpAddressValidator.isValidIpv4("256.1.1.1"))
        assertFalse(IpAddressValidator.isValidIpv4("192.168.1.999"))
    }

    @Test
    fun rejectsNonNumbersAndLeadingZeros() {
        assertFalse(IpAddressValidator.isValidIpv4("abc.def.ghi.jkl"))
        assertFalse(IpAddressValidator.isValidIpv4("192.168.01.5"))
        assertFalse(IpAddressValidator.isValidIpv4("192.168.-1.5"))
        assertFalse(IpAddressValidator.isValidIpv4("192.168.1.2a"))
    }

    @Test
    fun rejectsAddressesThatCannotBeATv() {
        assertFalse(IpAddressValidator.isValidIpv4("0.0.0.0"))
        assertFalse(IpAddressValidator.isValidIpv4("127.0.0.1"))
        assertFalse(IpAddressValidator.isValidIpv4("255.255.255.255"))
        assertFalse(IpAddressValidator.isValidIpv4("224.0.0.1"))
    }
}

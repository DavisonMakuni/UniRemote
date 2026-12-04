package com.purpleblues.uniremote.data

/** Checks the IP address a user types in for a television. */
object IpAddressValidator {

    /**
     * True if [input] is a usable IPv4 address for a device on a home network,
     * like 192.168.1.20. Spaces around it are ignored.
     */
    fun isValidIpv4(input: String): Boolean {
        val parts = input.trim().split(".")
        if (parts.size != 4) return false

        val numbers = parts.map { part ->
            // Digits only, 1 to 3 long, and no leading zero such as "01"
            if (part.isEmpty() || part.length > 3) return false
            if (!part.all { it in '0'..'9' }) return false
            if (part.length > 1 && part.startsWith("0")) return false
            part.toInt()
        }

        if (numbers.any { it > 255 }) return false

        val first = numbers[0]
        // 0.x.x.x is invalid, 127.x.x.x is this phone itself, 224+ is multicast/reserved
        if (first == 0 || first == 127 || first >= 224) return false

        return true
    }
}

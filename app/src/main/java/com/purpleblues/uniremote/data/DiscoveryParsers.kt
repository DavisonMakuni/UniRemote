package com.purpleblues.uniremote.data

import com.purpleblues.uniremote.model.TvBrand

/**
 * A TV found on the Wi-Fi network. [brand] is a best guess.
 * [uid] and [mac] identify the TV itself, so it can be found again if the router gives it a new IP address.
 */
data class DiscoveredTv(
    val ipAddress: String,
    val brand: TvBrand,
    val name: String,
    val uid: String? = null,
    val mac: String? = null
)

/** One TV that answered the SSDP search. */
data class SsdpReply(
    val ipAddress: String,
    /** Null when the TV answered a general search (DIAL) and its brand must be read from its description page. */
    val brand: TvBrand?,
    /** The address of the TV's description page, if it gave one. */
    val location: String?,
    val uid: String?
)

/** What a Roku says about itself on its device-info page. */
data class RokuInfo(
    val name: String?,
    val uid: String?,
    val mac: String?
)

/**
 * Plain text-reading functions for discovery, with no networking, so they can be unit tested.
 */
object DiscoveryParsers {

    /** The three searches sent to the network. Each targets one brand's remote-control service. */
    val SSDP_SEARCH_TARGETS = listOf(
        "roku:ecp",
        "urn:lge-com:service:webos-second-screen:1",
        "urn:samsung.com:device:RemoteControlReceiver:1",
        // DIAL is the "cast to TV" service. Samsung, LG, Roku and Hisense (VIDAA) TVs all offer it,
        // so this one search also finds TVs that ignore the brand-specific ones.
        "urn:dial-multiscreen-org:service:dial:1"
    )

    fun ssdpSearchMessage(searchTarget: String): String =
        "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 2\r\n" +
            "ST: $searchTarget\r\n\r\n"

    /** Reads one SSDP answer. Returns null if it isn't from a TV brand the app knows. */
    fun parseSsdp(response: String, sourceIp: String): SsdpReply? {
        val lines = response.lines()
        if (lines.firstOrNull()?.startsWith("HTTP/1.1 200") != true) return null

        val headers = lines.drop(1)
            .mapNotNull { line ->
                val colon = line.indexOf(':')
                if (colon <= 0) null else line.substring(0, colon).trim().lowercase() to line.substring(colon + 1).trim()
            }
            .toMap()

        val searchTarget = headers["st"].orEmpty()
        val usn = headers["usn"].orEmpty()
        val server = headers["server"].orEmpty()
        val haystack = "$searchTarget $usn $server".lowercase()

        val brand = when {
            "roku" in haystack -> TvBrand.Roku
            "lge" in haystack || "webos" in haystack -> TvBrand.LG
            "samsung" in haystack -> TvBrand.Samsung
            "dial-multiscreen" in haystack -> null
            else -> return null
        }

        val uid = if (brand == TvBrand.Roku) {
            // uuid:roku:ecp:<serial>
            usn.substringBefore("::").substringAfterLast(':').ifEmpty { null }
        } else {
            usn.substringBefore("::").ifEmpty { null }
        }

        return SsdpReply(sourceIp, brand, headers["location"], normalizeUid(uid))
    }

    /** "uuid:ABC" and "abc" are the same identity. */
    fun normalizeUid(uid: String?): String? =
        uid?.trim()?.removePrefix("uuid:")?.lowercase()?.ifEmpty { null }

    /**
     * Decides the brand from the "manufacturer" a TV states on its UPnP description page.
     * Only brands the app can control are returned. A Google / Android TV is never found this way,
     * because the same page is also served by Chromecast sticks, which have no remote.
     */
    fun brandFromManufacturer(manufacturer: String?): TvBrand? {
        val text = manufacturer?.lowercase() ?: return null
        return when {
            "samsung" in text -> TvBrand.Samsung
            "roku" in text -> TvBrand.Roku
            "hisense" in text -> TvBrand.Hisense
            Regex("\\blg\\b").containsMatchIn(text) || "lge" in text -> TvBrand.LG
            else -> null
        }
    }

    /** What a TV says about itself on its UPnP description page. */
    data class UpnpInfo(val friendlyName: String?, val manufacturer: String?, val modelName: String?)

    fun parseUpnpInfo(xml: String): UpnpInfo? {
        if (!xml.contains("<device", ignoreCase = true)) return null
        return UpnpInfo(
            friendlyName = parseFriendlyName(xml),
            manufacturer = tag(xml, "manufacturer"),
            modelName = tag(xml, "modelName")
        )
    }

    fun parseRokuInfo(xml: String): RokuInfo? {
        if (!xml.contains("<device-info")) return null
        val name = tag(xml, "user-device-name") ?: tag(xml, "friendly-device-name") ?: tag(xml, "model-name")
        val mac = tag(xml, "wifi-mac") ?: tag(xml, "ethernet-mac")
        return RokuInfo(name, normalizeUid(tag(xml, "serial-number")), mac)
    }

    /** The TV's name from a UPnP description page, without a leading "[LG]" style tag. */
    fun parseFriendlyName(xml: String): String? =
        tag(xml, "friendlyName")
            ?.replace(Regex("^\\[[^]]+]\\s*"), "")
            ?.trim()
            ?.ifEmpty { null }

    private fun tag(xml: String, name: String): String? =
        Regex("<$name>([^<]*)</$name>").find(xml)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
}

/** Decides which TV found on the network is the saved TV that has moved to a new IP address. */
object Relocation {

    /**
     * [savedOfSameBrand] is how many saved TVs share [saved]'s brand. When there is only one saved
     * TV of that brand and only one such TV on the network, they are assumed to be the same TV.
     */
    fun pick(saved: com.purpleblues.uniremote.model.TvDevice, savedOfSameBrand: Int, found: List<DiscoveredTv>): DiscoveredTv? {
        val candidates = found.filter { it.brand == saved.brand }

        saved.uid?.let { uid ->
            candidates.firstOrNull { it.uid.equals(uid, ignoreCase = true) }?.let { return it }
        }
        saved.macAddress?.let { mac ->
            candidates.firstOrNull { it.mac.equals(mac, ignoreCase = true) }?.let { return it }
        }
        candidates.singleOrNull { it.name == saved.name }?.let { return it }

        return if (savedOfSameBrand == 1 && candidates.size == 1) candidates.single() else null
    }
}

/** Wake-on-LAN: a packet that asks a sleeping TV's network card to switch the TV on. */
object WakeOnLan {

    /** 6 bytes of 0xFF followed by the MAC address 16 times. Null if [mac] isn't a valid MAC. */
    fun magicPacket(mac: String): ByteArray? {
        val parts = mac.trim().split(':', '-')
        if (parts.size != 6 || parts.any { it.length != 2 }) return null

        val bytes = ByteArray(6)
        for ((i, part) in parts.withIndex()) {
            bytes[i] = (part.toIntOrNull(16) ?: return null).toByte()
        }

        val packet = ByteArray(6 + 16 * 6) { 0xFF.toByte() }
        for (i in 0 until 16) System.arraycopy(bytes, 0, packet, 6 + i * 6, 6)
        return packet
    }
}

package com.purpleblues.uniremote.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.purpleblues.uniremote.model.TvBrand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Finds TVs on the same Wi-Fi network so the user doesn't have to type an IP address.
 *
 * It only uses the two ways devices are meant to announce themselves, and never scans addresses:
 *
 *  1. SSDP: a handful of small "who is there?" packets. Samsung, LG, Roku and Hisense TVs answer by
 *     themselves.
 *  2. mDNS (through Android's own NsdManager): Google TV / Android TV announces itself this way.
 *
 * An earlier version fell back to knocking on all 254 addresses of the network when nobody
 * answered. Routers and phones can treat that like a port scan, and Wi-Fi dropped out during
 * scans. That fallback has been removed. If a TV isn't found, it can still be added by typing its
 * IP address.
 *
 * It only looks at the local network and sends nothing to the internet.
 * NOT YET TESTED on real TVs.
 */
class TvDiscovery(context: Context) {

    private val appContext = context.applicationContext

    private val connectivity: ConnectivityManager? =
        appContext.getSystemService(ConnectivityManager::class.java)

    /** Emits each TV as soon as it is found. Finishes when the search is done. */
    fun scan(): Flow<DiscoveredTv> = channelFlow {
        val wifi = wifiNetwork() ?: return@channelFlow
        val ownIp = ownAddress(wifi) ?: return@channelFlow
        val seen = ConcurrentHashMap.newKeySet<String>()

        // Some phones drop multicast traffic to save power. The lock asks them not to while scanning.
        val multicastLock = acquireMulticastLock()
        try {
            coroutineScope {
                launch {
                    mdnsSearch { ip, name ->
                        if (ip != ownIp && seen.add(ip)) send(DiscoveredTv(ip, TvBrand.GoogleTv, name))
                    }
                }

                val replies = withContext(Dispatchers.IO) { ssdpSearch(wifi, ownIp) }
                for (reply in replies) {
                    launch(Dispatchers.IO) {
                        val tv = resolveReply(reply, wifi) ?: return@launch
                        if (seen.add(tv.ipAddress)) send(tv)
                    }
                }
            }
        } finally {
            try { multicastLock?.release() } catch (e: RuntimeException) { }
        }
    }.flowOn(Dispatchers.IO)

    /** Turns one SSDP answer into a TV. A general (DIAL) answer is identified from its description page. */
    private fun resolveReply(reply: SsdpReply, network: Network): DiscoveredTv? {
        if (reply.brand != null) {
            return describe(reply.ipAddress, reply.brand, reply.location, reply.uid, network)
        }

        val location = reply.location ?: return null
        val info = readUpnpInfo(network, location) ?: return null
        val brand = DiscoveryParsers.brandFromManufacturer(info.manufacturer) ?: return null
        return describe(reply.ipAddress, brand, location, reply.uid, network)
    }

    private fun acquireMulticastLock(): WifiManager.MulticastLock? = try {
        appContext.getSystemService(WifiManager::class.java)
            ?.createMulticastLock("uniremote-scan")
            ?.apply {
                setReferenceCounted(false)
                acquire()
            }
    } catch (e: SecurityException) {
        null
    }

    // MDNS (Google TV / Android TV)

    @Suppress("DEPRECATION")
    private suspend fun mdnsSearch(onFound: suspend (ip: String, name: String) -> Unit) {
        val nsd = appContext.getSystemService(NsdManager::class.java) ?: return
        val services = Channel<NsdServiceInfo>(Channel.UNLIMITED)

        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(serviceInfo: NsdServiceInfo) { services.trySend(serviceInfo) }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { services.close() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        try {
            nsd.discoverServices(MDNS_ANDROID_TV, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: RuntimeException) {
            return
        }

        try {
            withTimeoutOrNull(MDNS_WINDOW_MS) {
                for (service in services) {
                    // Android can resolve only one service at a time
                    val (ip, name) = resolveService(nsd, service) ?: continue
                    onFound(ip, name)
                }
            }
        } finally {
            try { nsd.stopServiceDiscovery(listener) } catch (e: IllegalArgumentException) { }
            services.close()
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveService(nsd: NsdManager, service: NsdServiceInfo): Pair<String, String>? =
        withTimeoutOrNull(MDNS_RESOLVE_TIMEOUT_MS) {
            suspendCancellableCoroutine<Pair<String, String>?> { continuation ->
                try {
                    nsd.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                            if (continuation.isActive) continuation.resume(null)
                        }

                        override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                            val host = serviceInfo.host
                            val result = if (host is Inet4Address && host.hostAddress != null) {
                                host.hostAddress!! to serviceInfo.serviceName
                            } else {
                                null
                            }
                            if (continuation.isActive) continuation.resume(result)
                        }
                    })
                } catch (e: RuntimeException) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        }

    /**
     * Checks one address that the user typed. Returns null if no known TV brand answers there.
     */
    suspend fun identify(ip: String): DiscoveredTv? = withContext(Dispatchers.IO) {
        val wifi = wifiNetwork()
        val open = PROBE_PORTS.filter { probe(wifi, ip, it, MANUAL_TIMEOUT_MS) == Probe.Open }.toSet()
        val brand = classify(open) ?: return@withContext null
        describe(ip, brand, null, null, wifi)
    }

    /** Asks a TV we already know about for the details that identify it. Used to fill in older saved TVs. */
    suspend fun describe(ip: String, brand: TvBrand): DiscoveredTv = withContext(Dispatchers.IO) {
        describe(ip, brand, null, null, wifiNetwork())
    }

    /**
     * Sends a Wake-on-LAN packet to a TV that is switched off but still listening on the network.
     * Returns whether the packet was sent, not whether the TV woke up.
     */
    suspend fun wake(mac: String): Boolean = withContext(Dispatchers.IO) {
        val packet = WakeOnLan.magicPacket(mac) ?: return@withContext false
        val wifi = wifiNetwork() ?: return@withContext false
        val ownIp = ownAddress(wifi) ?: return@withContext false
        val broadcast = ownIp.substringBeforeLast(".") + ".255"

        try {
            DatagramSocket().use { socket ->
                wifi.bindSocket(socket)
                socket.broadcast = true
                socket.send(DatagramPacket(packet, packet.size, InetAddress.getByName(broadcast), WAKE_ON_LAN_PORT))
            }
            true
        } catch (e: IOException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    // NETWORK

    @Suppress("DEPRECATION")
    private fun wifiNetwork(): Network? {
        val manager = connectivity ?: return null
        return manager.allNetworks.firstOrNull { network ->
            manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun ownAddress(network: Network): String? {
        val properties = connectivity?.getLinkProperties(network) ?: return null
        return properties.linkAddresses
            .map { it.address }
            .filterIsInstance<Inet4Address>()
            .firstOrNull()
            ?.hostAddress
    }

    // SSDP

    private fun ssdpSearch(network: Network, ownIp: String): List<SsdpReply> {
        val found = LinkedHashMap<String, SsdpReply>()
        try {
            DatagramSocket().use { socket ->
                network.bindSocket(socket)
                socket.soTimeout = SSDP_READ_SLICE_MS

                val group = InetAddress.getByName(SSDP_ADDRESS)

                // UDP can lose packets, so the three searches are sent twice, a moment apart
                repeat(2) { round ->
                    for (target in DiscoveryParsers.SSDP_SEARCH_TARGETS) {
                        val data = DiscoveryParsers.ssdpSearchMessage(target).toByteArray()
                        socket.send(DatagramPacket(data, data.size, group, SSDP_PORT))
                    }
                    if (round == 0) Thread.sleep(SSDP_RESEND_GAP_MS)
                }

                val deadline = System.currentTimeMillis() + SSDP_WINDOW_MS
                val buffer = ByteArray(2048)

                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (e: SocketTimeoutException) {
                        continue
                    }

                    val sourceIp = packet.address?.hostAddress ?: continue
                    if (sourceIp == ownIp) continue

                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    DiscoveryParsers.parseSsdp(text, sourceIp)?.let { found.putIfAbsent(sourceIp, it) }
                }
            }
        } catch (e: IOException) {
            // Whatever was found before the problem is still returned
        } catch (e: SecurityException) {
        }
        return found.values.toList()
    }

    // CHECK OF ONE ADDRESS THE USER TYPED

    private enum class Probe { Open, Refused, NoAnswer }

    private fun probe(network: Network?, ip: String, port: Int, timeoutMs: Int): Probe {
        return try {
            Socket().use { socket ->
                network?.bindSocket(socket)
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                Probe.Open
            }
        } catch (e: ConnectException) {
            // "Connection refused" means a device is there but nothing listens on that port
            if (e.message.orEmpty().contains("refused", ignoreCase = true)) Probe.Refused else Probe.NoAnswer
        } catch (e: IOException) {
            Probe.NoAnswer
        } catch (e: SecurityException) {
            Probe.NoAnswer
        }
    }

    // DETAILS OF ONE TV

    private fun describe(ip: String, brand: TvBrand, location: String?, uid: String?, network: Network?): DiscoveredTv {
        val fallbackName = "${brand.displayName} TV"

        return when (brand) {
            TvBrand.Samsung -> readSamsung(ip, network)
                ?.let { DiscoveredTv(ip, brand, it.name ?: fallbackName, it.uid ?: uid, it.mac) }

            TvBrand.Roku -> httpGet(network, ip, ROKU_PORT, "/query/device-info")
                ?.let(DiscoveryParsers::parseRokuInfo)
                ?.let { DiscoveredTv(ip, brand, it.name ?: fallbackName, it.uid ?: uid, it.mac) }

            TvBrand.LG, TvBrand.Hisense -> {
                val name = location?.let { readUpnpName(network, it) }
                DiscoveredTv(ip, brand, name ?: fallbackName, uid)
            }

            TvBrand.GoogleTv -> null
        } ?: DiscoveredTv(ip, brand, fallbackName, uid)
    }

    private class SamsungInfo(val name: String?, val uid: String?, val mac: String?)

    /** Samsung TVs serve a plain information page on port 8001 (the same page you can open in a browser). */
    private fun readSamsung(ip: String, network: Network?): SamsungInfo? {
        val body = httpGet(network, ip, SAMSUNG_INFO_PORT, "/api/v2/") ?: return null
        return try {
            val json = JSONObject(body)
            val device = json.optJSONObject("device")
            SamsungInfo(
                name = device?.optString("name")?.removePrefix("[TV] ")?.trim()?.takeIf { it.isNotEmpty() },
                uid = DiscoveryParsers.normalizeUid(json.optString("id").takeIf { it.isNotEmpty() }),
                mac = device?.optString("wifiMac")?.takeIf { it.isNotEmpty() }
            )
        } catch (e: JSONException) {
            null
        }
    }

    private fun readUpnpInfo(network: Network?, location: String): DiscoveryParsers.UpnpInfo? {
        val url = try { URL(location) } catch (e: IOException) { return null }
        val port = if (url.port == -1) 80 else url.port
        val body = httpGet(network, url.host, port, url.file.ifEmpty { "/" }) ?: return null
        return DiscoveryParsers.parseUpnpInfo(body)
    }

    private fun readUpnpName(network: Network?, location: String): String? {
        val url = try { URL(location) } catch (e: IOException) { return null }
        val port = if (url.port == -1) 80 else url.port
        val body = httpGet(network, url.host, port, url.file.ifEmpty { "/" }) ?: return null
        return DiscoveryParsers.parseFriendlyName(body)
    }

    /** A minimal HTTP/1.0 GET, so the TV replies in one piece and closes the connection. */
    private fun httpGet(network: Network?, host: String, port: Int, path: String): String? {
        return try {
            Socket().use { socket ->
                network?.bindSocket(socket)
                socket.connect(InetSocketAddress(host, port), INFO_CONNECT_TIMEOUT_MS)
                socket.soTimeout = INFO_READ_TIMEOUT_MS

                socket.getOutputStream().write("GET $path HTTP/1.0\r\nHost: $host\r\n\r\n".toByteArray())

                val response = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
                if (!response.startsWith("HTTP/1.")) return null
                response.substringAfter("\r\n\r\n", "").ifEmpty { null }
            }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }
    }

    companion object {
        private const val SSDP_ADDRESS = "239.255.255.250"
        private const val SSDP_PORT = 1900
        private const val WAKE_ON_LAN_PORT = 9
        private const val SSDP_WINDOW_MS = 3_000L
        private const val SSDP_READ_SLICE_MS = 500
        private const val SSDP_RESEND_GAP_MS = 300L

        private const val MANUAL_TIMEOUT_MS = 1_500

        private const val MDNS_ANDROID_TV = "_androidtvremote2._tcp"
        private const val MDNS_WINDOW_MS = 4_000L
        private const val MDNS_RESOLVE_TIMEOUT_MS = 1_500L

        private const val INFO_CONNECT_TIMEOUT_MS = 1_000
        private const val INFO_READ_TIMEOUT_MS = 1_500
        private const val SAMSUNG_INFO_PORT = 8001
        private const val ROKU_PORT = 8060

        /** The ports each brand's remote-control service is known to use. The Samsung port must stay first. */
        private val PROBE_PORTS = listOf(8002, 3000, 3001, 8060, 6466, 6467, 36669)

        /**
         * Guesses the brand from the open ports.
         * Brands that need two ports are less likely to be matched by accident
         * (for example, port 3000 alone is used by many ordinary programs).
         */
        fun classify(openPorts: Set<Int>): TvBrand? = when {
            8002 in openPorts -> TvBrand.Samsung
            3000 in openPorts && 3001 in openPorts -> TvBrand.LG
            8060 in openPorts -> TvBrand.Roku
            6466 in openPorts && 6467 in openPorts -> TvBrand.GoogleTv
            36669 in openPorts -> TvBrand.Hisense
            else -> null
        }
    }
}

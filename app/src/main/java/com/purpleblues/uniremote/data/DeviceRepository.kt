package com.purpleblues.uniremote.data

import android.content.Context
import com.purpleblues.uniremote.model.TvBrand
import com.purpleblues.uniremote.model.TvDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/**
 * Saves the list of paired TVs so they survive an app restart.
 *
 * Device details (name, IP, brand) are kept in one preferences file.
 * Secrets (pairing token, certificate fingerprint) are kept in a second file
 * and are encrypted with [TokenCipher].
 */
class DeviceRepository(
    context: Context,
    private val cipher: TokenCipher = TokenCipher()
) {

    private val devicePrefs =
        context.applicationContext.getSharedPreferences(DEVICES_FILE, Context.MODE_PRIVATE)

    private val secretPrefs =
        context.applicationContext.getSharedPreferences(SECRETS_FILE, Context.MODE_PRIVATE)

    private val lock = Any()

    private val _devices = MutableStateFlow(loadDevices())

    /** All saved TVs. Updates automatically when a TV is added, renamed or removed. */
    val devices: StateFlow<List<TvDevice>> = _devices.asStateFlow()

    fun getDevice(id: String): TvDevice? = _devices.value.firstOrNull { it.id == id }

    /** The TV that was connected last, so the app can reconnect on start. */
    var lastConnectedId: String?
        get() = devicePrefs.getString(KEY_LAST_CONNECTED, null)?.takeIf { getDevice(it) != null }
        set(value) {
            devicePrefs.edit().apply {
                if (value == null) remove(KEY_LAST_CONNECTED) else putString(KEY_LAST_CONNECTED, value)
            }.apply()
        }

    /**
     * Saves a new TV. If a TV with the same brand and IP address is already saved,
     * that existing TV is returned instead of creating a duplicate.
     */
    fun addDevice(
        name: String,
        ipAddress: String,
        brand: TvBrand = TvBrand.Samsung,
        macAddress: String? = null,
        room: String = "Living Room",
        uid: String? = null
    ): TvDevice = synchronized(lock) {
        val ip = ipAddress.trim()
        _devices.value.firstOrNull { it.brand == brand && it.ipAddress == ip }?.let { existing ->
            // Fill in identity details we didn't know before, without changing anything else
            if (existing.uid == null && uid != null || existing.macAddress == null && macAddress != null) {
                val merged = existing.copy(
                    uid = existing.uid ?: uid,
                    macAddress = existing.macAddress ?: macAddress
                )
                saveDevices(_devices.value.map { if (it.id == existing.id) merged else it })
                return merged
            }
            return existing
        }

        val device = TvDevice(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { "${brand.displayName} TV" },
            ipAddress = ip,
            brand = brand,
            macAddress = macAddress,
            room = room,
            uid = uid
        )
        saveDevices(_devices.value + device)
        device
    }

    fun renameDevice(id: String, newName: String) = synchronized(lock) {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return@synchronized
        saveDevices(_devices.value.map { if (it.id == id) it.copy(name = cleanName) else it })
    }

    /** The TV got a new IP address from the router. Keeps the pairing; only the address changes. */
    fun updateAddress(id: String, ipAddress: String) = synchronized(lock) {
        val ip = ipAddress.trim()
        saveDevices(_devices.value.map { if (it.id == id) it.copy(ipAddress = ip) else it })
    }

    /** Remembers details that identify the TV itself, so it can be found again later. */
    fun updateIdentity(id: String, uid: String?, macAddress: String?) = synchronized(lock) {
        saveDevices(_devices.value.map {
            if (it.id == id) it.copy(uid = it.uid ?: uid, macAddress = it.macAddress ?: macAddress) else it
        })
    }

    fun setRoom(id: String, room: String) = synchronized(lock) {
        saveDevices(_devices.value.map { if (it.id == id) it.copy(room = room) else it })
    }

    fun removeDevice(id: String) = synchronized(lock) {
        saveDevices(_devices.value.filterNot { it.id == id })
        secretPrefs.edit().remove(tokenKey(id)).remove(fingerprintKey(id)).apply()
        if (devicePrefs.getString(KEY_LAST_CONNECTED, null) == id) {
            devicePrefs.edit().remove(KEY_LAST_CONNECTED).apply()
        }
    }

    // SECRETS

    fun saveToken(deviceId: String, token: String) {
        secretPrefs.edit().putString(tokenKey(deviceId), cipher.encrypt(token)).apply()
    }

    fun getToken(deviceId: String): String? =
        secretPrefs.getString(tokenKey(deviceId), null)?.let { cipher.decrypt(it) }

    fun clearToken(deviceId: String) {
        secretPrefs.edit().remove(tokenKey(deviceId)).apply()
    }

    /** The TV's certificate fingerprint, remembered at first pairing (see Stage 2). */
    fun saveCertificateFingerprint(deviceId: String, fingerprint: String) {
        secretPrefs.edit().putString(fingerprintKey(deviceId), cipher.encrypt(fingerprint)).apply()
    }

    fun getCertificateFingerprint(deviceId: String): String? =
        secretPrefs.getString(fingerprintKey(deviceId), null)?.let { cipher.decrypt(it) }

    // STORAGE

    private fun saveDevices(devices: List<TvDevice>) {
        val array = JSONArray()
        devices.forEach { device ->
            array.put(
                JSONObject()
                    .put("id", device.id)
                    .put("name", device.name)
                    .put("ip", device.ipAddress)
                    .put("brand", device.brand.id)
                    .put("mac", device.macAddress ?: JSONObject.NULL)
                    .put("room", device.room)
                    .put("uid", device.uid ?: JSONObject.NULL)
            )
        }
        devicePrefs.edit().putString(KEY_DEVICES, array.toString()).apply()
        _devices.value = devices
    }

    private fun loadDevices(): List<TvDevice> {
        val json = devicePrefs.getString(KEY_DEVICES, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { index ->
                val item = array.getJSONObject(index)
                val brand = TvBrand.fromId(item.optString("brand")) ?: return@mapNotNull null
                TvDevice(
                    id = item.getString("id"),
                    name = item.getString("name"),
                    ipAddress = item.getString("ip"),
                    brand = brand,
                    macAddress = if (item.isNull("mac")) null else item.getString("mac"),
                    room = item.optString("room", "Living Room"),
                    uid = if (item.isNull("uid")) null else item.optString("uid").takeIf { it.isNotEmpty() }
                )
            }
        } catch (e: JSONException) {
            emptyList()
        }
    }

    private fun tokenKey(id: String) = "token_$id"
    private fun fingerprintKey(id: String) = "fingerprint_$id"

    private companion object {
        const val DEVICES_FILE = "uniremote_devices"
        const val SECRETS_FILE = "uniremote_secrets"
        const val KEY_DEVICES = "devices"
        const val KEY_LAST_CONNECTED = "last_connected_id"
    }
}

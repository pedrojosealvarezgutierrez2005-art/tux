package com.tux.assistant.server

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.random.Random

/**
 * A six digit code, valid for two minutes, links one device to this phone. The
 * phone then keeps a random token for that device, and only that token can use
 * Tux. Codes and tokens never leave the phone.
 */
class PairingStore(context: Context) {

    data class Device(val token: String, val name: String, val created: Long)

    private val prefs = context.getSharedPreferences("tux_pairing", Context.MODE_PRIVATE)
    private val random = SecureRandom()

    private var pendingCode: String? = null
    private var pendingUntil: Long = 0

    fun newCode(validSeconds: Int = 120): String {
        val code = (100000 + Random.nextInt(900000)).toString()
        pendingCode = code
        pendingUntil = System.currentTimeMillis() + validSeconds * 1000L
        return code
    }

    fun activeCode(): String? =
        if (pendingCode != null && System.currentTimeMillis() < pendingUntil) pendingCode else null

    fun secondsLeft(): Long =
        ((pendingUntil - System.currentTimeMillis()) / 1000L).coerceAtLeast(0)

    /** Returns a token for the new device, or null when the code is wrong or expired. */
    fun pair(code: String, deviceName: String): String? {
        val expected = activeCode() ?: return null
        if (!constantTimeEquals(expected, code.trim())) return null

        val token = ByteArray(32).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        val name = deviceName.take(60).ifBlank { "Dispositivo" }
        val devices = devices().toMutableList()
        devices.add(Device(token, name, System.currentTimeMillis()))
        save(devices)

        pendingCode = null
        pendingUntil = 0
        return token
    }

    fun isPaired(token: String): Boolean =
        token.isNotBlank() && devices().any { constantTimeEquals(it.token, token) }

    fun devices(): List<Device> {
        val raw = prefs.getString("devices", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                Device(
                    token = item.getString("token"),
                    name = item.optString("name", "Dispositivo"),
                    created = item.optLong("created", 0L),
                )
            }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun revoke(token: String) {
        save(devices().filterNot { it.token == token })
    }

    fun revokeAll() = save(emptyList())

    private fun save(devices: List<Device>) {
        val array = JSONArray()
        devices.forEach { device ->
            array.put(
                JSONObject()
                    .put("token", device.token)
                    .put("name", device.name)
                    .put("created", device.created),
            )
        }
        prefs.edit().putString("devices", array.toString()).apply()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}

package com.tux.assistant.license

import android.content.Context
import android.provider.Settings
import org.json.JSONObject
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * The licence of this copy of Tux. A licence is a short text that the seller
 * signs with a private key. The app checks the signature with the public key
 * below, so a licence cannot be invented or edited.
 *
 * Format: TUX1.<payload in base64>.<signature in base64>
 * Payload: {"plan":"personal","email":"...","exp":1893456000,"devices":["*"]}
 *
 * `exp` is the last valid second (Unix time). `devices` lists the device ids
 * that may use the licence, or "*" for any device.
 */
class Licencia(context: Context) {

    enum class Estado { PRUEBA, ACTIVA, VENCIDA }

    data class Info(
        val estado: Estado,
        val plan: String,
        val detalle: String,
        val diasRestantes: Int,
    )

    private val prefs = context.getSharedPreferences("tux_licencia", Context.MODE_PRIVATE)

    /** Short id of this phone. The buyer sends it to the seller to bind a licence. */
    val deviceId: String by lazy {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "sin-id"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    fun info(): Info {
        val guardada = prefs.getString("licencia", null)
        if (guardada != null) {
            val payload = leer(guardada)
                ?: return Info(Estado.VENCIDA, "", "La licencia guardada no es válida.", 0)
            val exp = payload.optLong("exp")
            val plan = payload.optString("plan", "personal")
            val restantes = ((exp - ahora()) / 86_400L).toInt()
            if (exp <= ahora()) {
                return Info(Estado.VENCIDA, plan, "La licencia venció.", 0)
            }
            val devices = payload.optJSONArray("devices")
            val permitido = devices == null || (0 until devices.length()).any {
                val d = devices.optString(it)
                d == "*" || d.equals(deviceId, ignoreCase = true)
            }
            if (!permitido) {
                return Info(Estado.VENCIDA, plan, "Esta licencia es de otro teléfono.", restantes)
            }
            return Info(Estado.ACTIVA, plan, "Licencia activa hasta el ${fecha(exp)}.", restantes)
        }

        val inicio = prefs.getLong("inicio_prueba", 0L)
        if (inicio == 0L) {
            prefs.edit().putLong("inicio_prueba", ahora()).apply()
            return Info(Estado.PRUEBA, "prueba", "Prueba gratis de $DIAS_PRUEBA días.", DIAS_PRUEBA)
        }
        val fin = inicio + DIAS_PRUEBA * 86_400L
        val restantes = ((fin - ahora()) / 86_400L).toInt()
        return if (fin <= ahora()) {
            // Nothing stops working without a licence: the app and its server are free on this phone.
            Info(Estado.PRUEBA, "prueba", "Sin licencia. Tux funciona igual: la licencia es opcional.", 0)
        } else {
            Info(Estado.PRUEBA, "prueba", "Prueba de $DIAS_PRUEBA días. Sin licencia, Tux funciona igual.", restantes)
        }
    }

    /** Saves a licence text. Returns null when it is correct, or the reason when it is not. */
    fun instalar(texto: String): String? {
        val limpio = texto.trim().replace("\n", "").replace("\r", "")
        if (!limpio.startsWith(PREFIJO + ".")) return "El texto no es una licencia de Tux."
        val payload = leer(limpio) ?: return "La firma de la licencia no es válida."
        if (payload.optLong("exp") <= ahora()) return "Esa licencia ya venció."
        val devices = payload.optJSONArray("devices")
        val permitido = devices == null || (0 until devices.length()).any {
            val d = devices.optString(it)
            d == "*" || d.equals(deviceId, ignoreCase = true)
        }
        if (!permitido) return "Esa licencia es para otro teléfono."
        prefs.edit().putString("licencia", limpio).apply()
        return null
    }

    fun olvidar() = prefs.edit().remove("licencia").apply()

    /** Checks the format and the signature. Returns the payload, or null when it is wrong. */
    private fun leer(texto: String): JSONObject? {
        return try {
            val partes = texto.split(".")
            if (partes.size != 3 || partes[0] != PREFIJO) return null
            val payloadBytes = Base64.getUrlDecoder().decode(partes[1])
            val firma = Base64.getUrlDecoder().decode(partes[2])
            val clave = KeyFactory.getInstance("RSA")
                .generatePublic(X509EncodedKeySpec(Base64.getMimeDecoder().decode(CLAVE_PUBLICA)))
            val verifier = Signature.getInstance("SHA256withRSA")
            verifier.initVerify(clave)
            verifier.update(partes[1].toByteArray())
            if (!verifier.verify(firma)) return null
            JSONObject(String(payloadBytes))
        } catch (t: Throwable) {
            null
        }
    }

    private fun ahora(): Long = System.currentTimeMillis() / 1000L

    private fun fecha(epoch: Long): String =
        java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale("es", "ES"))
            .format(java.util.Date(epoch * 1000L))

    companion object {
        const val PREFIJO = "TUX1"
        const val DIAS_PRUEBA = 14

        /** Public half of the seller key. The private half stays outside the app. */
        const val CLAVE_PUBLICA =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtx0HiUrjEGpYjQBKU3wJ" +
                "F19RO3Ni3DzTnCWA6p/5tw+GFkQs375hSLsXwZQwHBHO3M6o97Tf43+IwiQYXoiC" +
                "IgRKaHwgIFgVBG06XeJhzLugQSaPSo6TcFuFJiNctVwUYL+FQIXdVUcIm7tIxj4r" +
                "hWq82Ebw8N5VoH4Gd5WOTvTl1YzgOX9sJk3qomy2p7z+CJJRjPklhCyGEOwRmugX" +
                "FMViyzwurFwNe4Zgt+C/n5Hyuc6hQfUFoV6y7tgRBA/07UtShyBTP4vVrN9XpOHn" +
                "qlAEIycgYc/EDopH9YNIlLvrbu7MObEqtoLqdgxI2jQOhqXY0hDQHu9teGMJwMUb" +
                "qwIDAQAB"
    }
}

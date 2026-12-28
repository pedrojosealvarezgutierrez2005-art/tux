package com.tux.assistant.updates

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.tux.assistant.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Looks for a newer release on GitHub, downloads its APK and asks Android to
 * install it. The phone needs internet and the "install unknown apps" permission.
 */
object Updater {

    private const val API =
        "https://api.github.com/repos/pedrojosealvarezgutierrez2005-art/tux/releases/latest"
    private const val API_LISTA =
        "https://api.github.com/repos/pedrojosealvarezgutierrez2005-art/tux/releases?per_page=20"

    data class Release(val tag: String, val notes: String, val apkUrl: String?)

    /** The last published release, or null when there is no internet or no release. */
    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Tux-Android")
            }
            try {
                if (connection.responseCode != 200) return@runCatching null
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name")
                val notes = json.optString("body")
                val assets = json.optJSONArray("assets")
                var apk: String? = null
                if (assets != null) {
                    for (index in 0 until assets.length()) {
                        val asset = assets.getJSONObject(index)
                        val name = asset.optString("name")
                        if (name.endsWith(".apk")) {
                            apk = asset.optString("browser_download_url")
                            break
                        }
                    }
                }
                Release(tag, notes, apk)
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    /**
     * The newest release older than this build, so the user can go back when a
     * new version does not work on the phone.
     */
    suspend fun anterior(): Release? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(API_LISTA).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Tux-Android")
            }
            try {
                if (connection.responseCode != 200) return@runCatching null
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                val list = org.json.JSONArray(body)
                for (index in 0 until list.length()) {
                    val json = list.getJSONObject(index)
                    val tag = json.optString("tag_name")
                    if (compare(tag, BuildConfig.VERSION_NAME) >= 0) continue
                    val assets = json.optJSONArray("assets") ?: continue
                    for (assetIndex in 0 until assets.length()) {
                        val asset = assets.getJSONObject(assetIndex)
                        if (asset.optString("name").endsWith(".apk")) {
                            return@runCatching Release(
                                tag,
                                json.optString("body"),
                                asset.optString("browser_download_url"),
                            )
                        }
                    }
                }
                null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    /** True when the tag of the release is newer than this build. */
    fun esNueva(tag: String): Boolean = compare(tag, BuildConfig.VERSION_NAME) > 0

    fun compare(a: String, b: String): Int {
        fun parts(value: String) = value.trim().removePrefix("v").split(".")
            .map { it.takeWhile { char -> char.isDigit() }.toIntOrNull() ?: 0 }
        val left = parts(a)
        val right = parts(b)
        for (i in 0 until maxOf(left.size, right.size)) {
            val one = left.getOrElse(i) { 0 }
            val two = right.getOrElse(i) { 0 }
            if (one != two) return one.compareTo(two)
        }
        return 0
    }

    /** Downloads the APK into the cache and reports 0..100. */
    suspend fun descargar(ctx: Context, url: String, progreso: (Int) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
            val target = File(dir, "tux-update.apk")
            if (target.exists()) target.delete()
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Tux-Android")
            }
            try {
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) progreso(((done * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            progreso(100)
            target
        }

    /** Opens the Android installer for the downloaded APK. */
    fun instalar(ctx: Context, file: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    /** Opens the release page in the browser, for when the direct install fails. */
    fun abrirPagina(ctx: Context, url: String = "https://github.com/pedrojosealvarezgutierrez2005-art/tux/releases") {
        runCatching {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

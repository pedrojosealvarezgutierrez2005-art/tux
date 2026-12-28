package com.tux.assistant.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.Locale

/** An app that can be opened from the launcher. */
data class LauncherApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap,
    val category: String,
)

/**
 * Reads the launchable apps of the phone and groups them by kind. The grouping
 * uses the package name and the label, so it works offline and needs no learning.
 */
object AppCatalog {

    const val OTRAS = "Otras"

    private val categorias = linkedMapOf(
        "Social" to setOf(
            "whatsapp", "telegram", "instagram", "facebook", "messenger", "twitter", "tiktok",
            "snapchat", "discord", "signal", "reddit", "linkedin", "youtube", "threads",
            "viber", "line", "wechat", "pinterest",
        ),
        "Trabajo" to setOf(
            "gmail", "outlook", "drive", "docs", "sheets", "slides", "office", "word", "excel",
            "slack", "teams", "zoom", "meet", "notion", "trello", "keep", "calendar", "notes",
            "mail", "dropbox", "onedrive", "github", "termux",
        ),
        "Juegos" to setOf(
            "game", "juego", "play", "minecraft", "roblox", "pubg", "freefire", "clash",
            "candy", "among", "brawl", "clashroyale", "stumble", "subway",
        ),
        "Multimedia" to setOf(
            "spotify", "music", "musica", "video", "player", "netflix", "vlc", "camara",
            "camera", "gallery", "galeria", "fotos", "photos", "podcast", "radio", "twitch",
            "deezer", "soundcloud",
        ),
        "Sistema" to setOf(
            "settings", "ajustes", "phone", "telefono", "dialer", "contacts", "contactos",
            "files", "archivos", "calculator", "calculadora", "clock", "reloj", "calendar",
            "camera", "camara", "launcher", "playstore", "vending", "permission", "sim",
        ),
    )

    fun load(ctx: Context): List<LauncherApp> {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val found = try {
            pm.queryIntentActivities(intent, 0)
        } catch (t: Throwable) {
            emptyList()
        }
        val own = ctx.packageName
        return found
            .asSequence()
            .filter { it.activityInfo.packageName != own }
            .distinctBy { it.activityInfo.packageName + "/" + it.activityInfo.name }
            .mapNotNull { info ->
                val pkg = info.activityInfo.packageName
                val label = try {
                    info.loadLabel(pm).toString()
                } catch (t: Throwable) {
                    pkg
                }
                val icon = iconOf(info.loadIcon(pm)) ?: return@mapNotNull null
                LauncherApp(
                    packageName = pkg,
                    activityName = info.activityInfo.name,
                    label = label,
                    icon = icon,
                    category = categoryOf(pkg, label),
                )
            }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
            .toList()
    }

    private fun iconOf(drawable: Drawable?): ImageBitmap? = try {
        drawable?.toBitmap(width = 128, height = 128)?.asImageBitmap()
    } catch (t: Throwable) {
        null
    }

    /** The category of an app. The package name wins, then the label. */
    fun categoryOf(pkg: String, label: String): String {
        val haystack = (pkg + " " + label).lowercase(Locale.getDefault())
        if (pkg == "com.android.chrome" || pkg.contains("browser") || haystack.contains("navegador")) {
            return "Sistema"
        }
        categorias.forEach { (name, words) ->
            if (words.any { haystack.contains(it) }) return name
        }
        return OTRAS
    }

    fun open(ctx: Context, app: LauncherApp) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(app.packageName, app.activityName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        runCatching { ctx.startActivity(intent) }
    }

    fun info(ctx: Context, packageName: String) {
        val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }
}

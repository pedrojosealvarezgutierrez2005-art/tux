package com.tux.assistant.launcher

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** Helpers to make Tux the default home screen and to detect when it is not. */
object PantallaInicio {

    private fun casa(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    /** True when the phone shows Tux after the user presses Home. */
    fun esTux(ctx: Context): Boolean = esTux(ctx.packageName) {
        runCatching {
            ctx.packageManager.resolveActivity(casa(), PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull()
    }

    /** The same check with the answer given by the caller: the simulator uses it. */
    internal fun esTux(paquete: String, responder: () -> ResolveInfo?): Boolean =
        responder()?.activityInfo?.packageName == paquete

    /** Android 10 and newer ask for the home role; older phones use a settings page. */
    fun intentRol(ctx: Context): Intent? {
        if (Build.VERSION.SDK_INT < 29) return null
        val gestor = runCatching { ctx.getSystemService(RoleManager::class.java) }.getOrNull() ?: return null
        if (!gestor.isRoleAvailable(RoleManager.ROLE_HOME)) return null
        if (gestor.isRoleHeld(RoleManager.ROLE_HOME)) return null
        return runCatching { gestor.createRequestRoleIntent(RoleManager.ROLE_HOME) }.getOrNull()
    }

    /** Opens the Android page where the user picks the home app. */
    fun abrirAjustes(ctx: Context) {
        val pantallas = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${ctx.packageName}"),
            ),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in pantallas) {
            val ok = runCatching {
                ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (ok) return
        }
    }

    /** Tries the role first and falls back to the settings page. */
    fun pedir(ctx: Context): Intent? = intentRol(ctx) ?: run { abrirAjustes(ctx); null }
}

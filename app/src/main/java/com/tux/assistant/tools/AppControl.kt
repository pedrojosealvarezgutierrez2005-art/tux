package com.tux.assistant.tools

import android.content.Context
import android.content.Intent
import java.util.Locale

object AppControl {

    fun open(ctx: Context, name: String): String {
        val pm = ctx.packageManager
        val query = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(query, 0)
        if (apps.isEmpty()) return "No puedo ver las apps instaladas. Revisa el permiso de apps en Ajustes."

        val needle = name.lowercase(Locale.ROOT).trim()
        val exact = apps.firstOrNull { it.loadLabel(pm).toString().lowercase(Locale.ROOT) == needle }
        val partial = apps.firstOrNull {
            val label = it.loadLabel(pm).toString().lowercase(Locale.ROOT)
            val pkg = it.activityInfo.packageName.lowercase(Locale.ROOT)
            label.contains(needle) || pkg.contains(needle)
        }
        val chosen = exact ?: partial ?: return run {
            val names = apps.map { it.loadLabel(pm).toString() }.distinct().sorted().take(25)
            "No encontré \"$name\". Algunas apps instaladas son: ${names.joinToString(", ")}"
        }

        val launch = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(chosen.activityInfo.packageName, chosen.activityInfo.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(launch)
            "Abrí ${chosen.loadLabel(pm)}."
        } catch (t: Throwable) {
            "No pude abrir ${chosen.loadLabel(pm)}: ${t.message}"
        }
    }
}

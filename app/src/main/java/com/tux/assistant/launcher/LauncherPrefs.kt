package com.tux.assistant.launcher

import android.content.Context

/**
 * What the launcher remembers: its look, the categories the user made, the
 * category the user gave to an app and the apps pinned to the home screen.
 *
 * An app without a category chosen by the user keeps the automatic one, so the
 * launcher still sorts new apps by itself.
 */
object LauncherPrefs {

    private const val FILE = "tux_launcher"
    private const val SEP = "\u0001"

    data class Ajustes(
        val columnas: Int = 4,
        val buscar: Boolean = true,
        val stats: Boolean = true,
        val reloj: Boolean = true,
        val categorias: Boolean = true,
        val etiquetas: Boolean = true,
        val fijados: Boolean = true,
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun ajustes(ctx: Context): Ajustes {
        val p = prefs(ctx)
        return Ajustes(
            columnas = p.getInt("columnas", 4).coerceIn(3, 6),
            buscar = p.getBoolean("buscar", true),
            stats = p.getBoolean("stats", true),
            reloj = p.getBoolean("reloj", true),
            categorias = p.getBoolean("categorias", true),
            etiquetas = p.getBoolean("etiquetas", true),
            fijados = p.getBoolean("fijados", true),
        )
    }

    fun guardarAjustes(ctx: Context, a: Ajustes) {
        prefs(ctx).edit()
            .putInt("columnas", a.columnas.coerceIn(3, 6))
            .putBoolean("buscar", a.buscar)
            .putBoolean("stats", a.stats)
            .putBoolean("reloj", a.reloj)
            .putBoolean("categorias", a.categorias)
            .putBoolean("etiquetas", a.etiquetas)
            .putBoolean("fijados", a.fijados)
            .apply()
    }

    /** The categories the user made, in the order they made them. */
    fun categorias(ctx: Context): List<String> =
        prefs(ctx).getString("categorias_propias", "").orEmpty()
            .split(SEP)
            .filter { it.isNotBlank() }

    fun agregarCategoria(ctx: Context, nombre: String): Boolean {
        val limpio = nombre.trim().take(24)
        if (limpio.isBlank()) return false
        val actuales = categorias(ctx)
        if (actuales.any { it.equals(limpio, ignoreCase = true) }) return false
        prefs(ctx).edit().putString("categorias_propias", (actuales + limpio).joinToString(SEP)).apply()
        return true
    }

    fun borrarCategoria(ctx: Context, nombre: String) {
        val p = prefs(ctx)
        p.edit()
            .putString("categorias_propias", categorias(ctx).filter { it != nombre }.joinToString(SEP))
            .apply()
        // Apps in that category go back to the automatic one.
        overrides(ctx).filterValues { it == nombre }.keys.forEach { pkg ->
            p.edit().remove("cat:$pkg").apply()
        }
    }

    fun renombrarCategoria(ctx: Context, viejo: String, nuevo: String): Boolean {
        val limpio = nuevo.trim().take(24)
        if (limpio.isBlank() || limpio == viejo) return false
        val p = prefs(ctx)
        val lista = categorias(ctx).map { if (it == viejo) limpio else it }
        p.edit().putString("categorias_propias", lista.joinToString(SEP)).apply()
        overrides(ctx).filterValues { it == viejo }.forEach { (pkg, _) ->
            p.edit().putString("cat:$pkg", limpio).apply()
        }
        return true
    }

    /** The category the user gave to this package, or null to keep the automatic one. */
    fun categoriaManual(ctx: Context, pkg: String): String? =
        prefs(ctx).getString("cat:$pkg", null)

    fun mover(ctx: Context, pkg: String, categoria: String?) {
        if (categoria.isNullOrBlank()) prefs(ctx).edit().remove("cat:$pkg").apply()
        else prefs(ctx).edit().putString("cat:$pkg", categoria).apply()
    }

    fun categoriaDe(ctx: Context, app: LauncherApp): String =
        categoriaManual(ctx, app.packageName) ?: app.category

    private fun overrides(ctx: Context): Map<String, String> =
        prefs(ctx).all.mapNotNull { (k, v) ->
            if (k.startsWith("cat:") && v is String) k.removePrefix("cat:") to v else null
        }.toMap()

    /** Apps pinned to the home screen, as "package/activity". */
    fun fijados(ctx: Context): List<String> =
        prefs(ctx).getString("fijados", "").orEmpty()
            .split("\n")
            .filter { it.isNotBlank() }

    fun estaFijado(ctx: Context, app: LauncherApp): Boolean =
        clave(app) in fijados(ctx)

    fun alternarFijado(ctx: Context, app: LauncherApp): Boolean {
        val clave = clave(app)
        val actuales = fijados(ctx)
        return if (clave in actuales) {
            prefs(ctx).edit().putString("fijados", (actuales - clave).joinToString("\n")).apply()
            false
        } else {
            prefs(ctx).edit().putString("fijados", (actuales + clave).joinToString("\n")).apply()
            true
        }
    }

    fun clave(app: LauncherApp): String = app.packageName + "/" + app.activityName
}

package com.tux.assistant.voz.dsp

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.sqrt

/**
 * Lo que hace distinta una voz: su tono (frecuencia fundamental), la inclinación del espectro
 * (cuánto graves tiene) y el brillo (dónde está el centro de energía).
 */
data class PerfilVoz(
    val tono: Float,
    val inclinacion: Float,
    val brillo: Float,
) {
    val valido: Boolean get() = tono > 0f
}

/** Mide un perfil de voz a partir de audio mono. No necesita internet ni modelos. */
object Analisis {

    const val SR = 24_000
    private const val VENTANA = 1024
    private const val MAX_MARCOS = 160
    private const val TONO_MIN = 60f
    private const val TONO_MAX = 400f

    fun analizar(audio: FloatArray, frecuencia: Int = SR): PerfilVoz {
        if (audio.size < VENTANA * 2) return PerfilVoz(0f, 0f, 0f)

        val marcos = ArrayList<Int>()
        var p = 0
        while (p + VENTANA <= audio.size) {
            marcos.add(p)
            p += VENTANA
        }
        // Más de 160 marcos no aporta y cuesta tiempo de CPU.
        val paso = (marcos.size / MAX_MARCOS).coerceAtLeast(1)
        val usados = marcos.filterIndexed { i, _ -> i % paso == 0 }

        val energias = usados.map { rms(audio, it) }
        val maxima = energias.maxOrNull() ?: 0f
        if (maxima < 1e-4f) return PerfilVoz(0f, 0f, 0f)

        val tonos = ArrayList<Float>()
        val espectro = FloatArray(VENTANA / 2)
        var marcosUtiles = 0

        for ((i, inicio) in usados.withIndex()) {
            if (energias[i] < maxima * 0.15f) continue
            marcosUtiles++

            val tono = tonoDelMarco(audio, inicio, frecuencia)
            if (tono > 0f) tonos.add(tono)

            // Espectro medio con ventana de Hann.
            val re = FloatArray(VENTANA)
            val im = FloatArray(VENTANA)
            for (k in 0 until VENTANA) {
                val w = 0.5f - 0.5f * kotlin.math.cos(2.0 * Math.PI * k / (VENTANA - 1)).toFloat()
                re[k] = audio[inicio + k] * w
            }
            Fft.transformar(re, im)
            for (k in espectro.indices) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                espectro[k] += m
            }
        }
        if (marcosUtiles == 0) return PerfilVoz(0f, 0f, 0f)

        val tono = if (tonos.isEmpty()) 0f else mediana(tonos)
        val resolucion = frecuencia.toFloat() / VENTANA

        var sumaX = 0f
        var sumaY = 0f
        var sumaXX = 0f
        var sumaXY = 0f
        var n = 0
        for (k in espectro.indices) {
            val f = k * resolucion
            if (f < 100f || f > 4_000f) continue
            val x = log2(f / 1_000f)
            val y = 20f * log10(espectro[k] / marcosUtiles + 1e-6f)
            sumaX += x; sumaY += y; sumaXX += x * x; sumaXY += x * y
            n++
        }
        val inclinacion = if (n > 8) {
            val divisor = n * sumaXX - sumaX * sumaX
            if (abs(divisor) < 1e-6f) 0f else (n * sumaXY - sumaX * sumaY) / divisor
        } else 0f

        var num = 0f
        var den = 0f
        for (k in espectro.indices) {
            val f = k * resolucion
            if (f < 100f || f > 6_000f) continue
            num += f * espectro[k]
            den += espectro[k]
        }
        val brillo = if (den > 0f) num / den else 0f

        return PerfilVoz(tono, inclinacion, brillo)
    }

    /** Frecuencia fundamental de un marco por autocorrelación normalizada. 0 si no hay voz. */
    private fun tonoDelMarco(audio: FloatArray, inicio: Int, frecuencia: Int): Float {
        val desde = (frecuencia / TONO_MAX).toInt().coerceAtLeast(2)
        val hasta = (frecuencia / TONO_MIN).toInt().coerceAtMost(VENTANA - 1)
        var mejor = 0f
        var mejorPunto = 0
        for (retardo in desde..hasta) {
            var num = 0f
            var e1 = 0f
            var e2 = 0f
            var i = 0
            while (i + retardo < VENTANA) {
                val a = audio[inicio + i]
                val b = audio[inicio + i + retardo]
                num += a * b
                e1 += a * a
                e2 += b * b
                i += 2
            }
            val r = num / (sqrt(e1 * e2) + 1e-9f)
            if (r > mejor) {
                mejor = r
                mejorPunto = retardo
            }
        }
        if (mejor < 0.4f || mejorPunto == 0) return 0f
        return frecuencia.toFloat() / mejorPunto
    }

    private fun rms(audio: FloatArray, inicio: Int): Float {
        var suma = 0f
        for (i in 0 until VENTANA) {
            val v = audio[inicio + i]
            suma += v * v
        }
        return sqrt(suma / VENTANA)
    }

    private fun mediana(valores: MutableList<Float>): Float {
        valores.sort()
        val medio = valores.size / 2
        return if (valores.size % 2 == 0) (valores[medio - 1] + valores[medio]) / 2f else valores[medio]
    }
}

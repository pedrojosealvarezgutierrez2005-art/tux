package com.tux.assistant.voz.dsp

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log2
import kotlin.math.pow

/**
 * Convierte la voz del motor del sistema en la voz del usuario. Mueve el tono hacia el tono del
 * usuario sin cambiar la duración y ajusta la inclinación del espectro (graves y agudos).
 */
object Procesador {

    const val SR = 24_000

    fun aplicar(audio: FloatArray, perfil: PerfilVoz, frecuencia: Int = SR): FloatArray {
        if (audio.size < 2_048) return audio
        var salida = audio

        val base = Analisis.analizar(audio, frecuencia)
        if (perfil.tono > 0f && base.tono > 0f) {
            val razon = (perfil.tono / base.tono).coerceIn(0.6f, 1.7f)
            if (abs(razon - 1f) > 0.03f) salida = cambiarTono(salida, razon, frecuencia)
        }

        if (perfil.valido) {
            val despues = Analisis.analizar(salida, frecuencia)
            if (despues.valido || despues.inclinacion != 0f) {
                val diferencia = (perfil.inclinacion - despues.inclinacion).coerceIn(-8f, 8f)
                if (abs(diferencia) > 0.6f) salida = ecualizar(salida, diferencia * 0.8f, frecuencia)
            }
        }
        return normalizar(salida)
    }

    /** Sube o baja el tono. Remuestrea y luego estira el tiempo para conservar la duración. */
    fun cambiarTono(audio: FloatArray, razon: Float, frecuencia: Int = SR): FloatArray {
        if (razon == 1f || audio.isEmpty()) return audio
        val largoNuevo = (audio.size / razon).toInt().coerceAtLeast(1)
        val remuestreado = FloatArray(largoNuevo)
        var x = 0f
        for (i in 0 until largoNuevo) {
            val a = x.toInt().coerceAtMost(audio.size - 1)
            val b = (a + 1).coerceAtMost(audio.size - 1)
            val f = x - a
            remuestreado[i] = audio[a] * (1f - f) + audio[b] * f
            x += razon
        }
        // El remuestreo acortó o alargó el audio; WSOLA lo devuelve a su duración.
        val factor = audio.size.toFloat() / largoNuevo
        return wsola(remuestreado, factor, frecuencia)
    }

    /** Estira el tiempo sin cambiar el tono (overlap-add con búsqueda de mejor empalme). */
    private fun wsola(entrada: FloatArray, factor: Float, frecuencia: Int): FloatArray {
        if (factor <= 0f) return entrada
        val n = 1024
        val salto = 256
        val avance = salto / factor
        if (entrada.size < n * 2) return entrada

        val ventana = FloatArray(n) { k ->
            0.5f - 0.5f * cos(2.0 * Math.PI * k / (n - 1)).toFloat()
        }
        val largo = (entrada.size * factor).toInt() + n
        val salida = FloatArray(largo)
        val norma = FloatArray(largo)

        val tolerancia = 40
        var posOut = 0
        var posIn = 0f
        var continuacion: FloatArray? = null

        while (posOut + n < largo) {
            var base = posIn.toInt()
            if (base + n > entrada.size) break

            if (continuacion != null) {
                var mejor = base
                var mejorPuntos = -Float.MAX_VALUE
                val desde = (base - tolerancia).coerceAtLeast(0)
                val hasta = (base + tolerancia).coerceAtMost(entrada.size - n - salto)
                var candidato = desde
                while (candidato <= hasta) {
                    var suma = 0f
                    var i = 0
                    while (i < continuacion.size) {
                        suma += continuacion[i] * entrada[candidato + salto + i]
                        i += 4
                    }
                    if (suma > mejorPuntos) {
                        mejorPuntos = suma
                        mejor = candidato
                    }
                    candidato += 4
                }
                base = mejor
            }

            for (i in 0 until n) {
                salida[posOut + i] += entrada[base + i] * ventana[i]
                norma[posOut + i] += ventana[i]
            }
            continuacion = FloatArray(n - salto) { entrada[base + salto + it] }
            posOut += salto
            posIn += avance
        }

        for (i in salida.indices) {
            if (norma[i] > 1e-3f) salida[i] /= norma[i]
        }
        return recortar(salida, (entrada.size * factor).toInt())
    }

    /** Ajusta graves y agudos según la diferencia de inclinación (dB por octava). */
    fun ecualizar(audio: FloatArray, diferencia: Float, frecuencia: Int = SR): FloatArray {
        val alfa = exp(-2.0 * Math.PI * 1_000.0 / frecuencia).toFloat()
        val gananciaGraves = 10f.pow(diferencia * log2(300f / 1_000f) / 20f)
        val gananciaAgudos = 10f.pow(diferencia * log2(4_000f / 1_000f) / 20f)

        val salida = FloatArray(audio.size)
        var estado = 0f
        for (i in audio.indices) {
            estado = alfa * estado + (1f - alfa) * audio[i]
            val graves = estado
            val agudos = audio[i] - graves
            salida[i] = graves * gananciaGraves + agudos * gananciaAgudos
        }
        return salida
    }

    fun normalizar(audio: FloatArray, picoObjetivo: Float = 0.92f): FloatArray {
        var pico = 0f
        for (v in audio) {
            val a = abs(v)
            if (a > pico) pico = a
        }
        if (pico < 1e-5f || pico <= picoObjetivo) return audio
        val factor = picoObjetivo / pico
        for (i in audio.indices) audio[i] *= factor
        return audio
    }

    private fun recortar(audio: FloatArray, largo: Int): FloatArray =
        if (largo in 1..audio.size) audio.copyOf(largo) else audio
}

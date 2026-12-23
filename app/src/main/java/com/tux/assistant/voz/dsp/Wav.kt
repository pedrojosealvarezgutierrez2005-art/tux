package com.tux.assistant.voz.dsp

import java.io.File
import java.io.RandomAccessFile

/** Lee y escribe WAV de 8 o 16 bits. Lo que devuelve el motor de voz del sistema no siempre es 24 kHz. */
object Wav {

    class Audio(val muestras: FloatArray, val frecuencia: Int)

    fun leer(archivo: File): Audio? = runCatching { leer(archivo.readBytes()) }.getOrNull()

    fun leer(bytes: ByteArray): Audio? {
        if (bytes.size < 44) return null
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null

        var pos = 12
        var canales = 1
        var frecuencia = 24_000
        var bits = 16
        var datosInicio = -1
        var datosLargo = 0

        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val largo = intLe(bytes, pos + 4)
            val cuerpo = pos + 8
            when (id) {
                "fmt " -> {
                    if (largo >= 16 && cuerpo + 16 <= bytes.size) {
                        canales = shortLe(bytes, cuerpo + 2).toInt().coerceAtLeast(1)
                        frecuencia = intLe(bytes, cuerpo + 4).coerceAtLeast(8_000)
                        bits = shortLe(bytes, cuerpo + 14).toInt()
                    }
                }
                "data" -> {
                    datosInicio = cuerpo
                    datosLargo = if (largo > 0 && cuerpo + largo <= bytes.size) largo else bytes.size - cuerpo
                }
            }
            if (largo <= 0) break
            pos = cuerpo + largo + (largo and 1)
        }
        if (datosInicio < 0 || datosLargo <= 0) return null

        val bytesPorMuestra = (bits / 8).coerceAtLeast(1)
        val total = datosLargo / (bytesPorMuestra * canales)
        if (total <= 0) return null
        val muestras = FloatArray(total)
        var p = datosInicio
        for (i in 0 until total) {
            var suma = 0f
            for (c in 0 until canales) {
                suma += when (bits) {
                    8 -> ((bytes[p].toInt() and 0xFF) - 128) / 128f
                    32 -> floatLe(bytes, p)
                    else -> shortLe(bytes, p) / 32_768f
                }
                p += bytesPorMuestra
            }
            muestras[i] = suma / canales
        }
        return Audio(muestras, frecuencia)
    }

    fun escribir(archivo: File, muestras: FloatArray, frecuencia: Int) {
        val datos = ByteArray(muestras.size * 2)
        var p = 0
        for (m in muestras) {
            val v = (m.coerceIn(-1f, 1f) * 32_767f).toInt()
            datos[p++] = (v and 0xFF).toByte()
            datos[p++] = ((v shr 8) and 0xFF).toByte()
        }
        RandomAccessFile(archivo, "rw").use { out ->
            out.setLength(0)
            out.writeBytes("RIFF")
            out.writeInt(Integer.reverseBytes(36 + datos.size))
            out.writeBytes("WAVEfmt ")
            out.writeInt(Integer.reverseBytes(16))
            out.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            out.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            out.writeInt(Integer.reverseBytes(frecuencia))
            out.writeInt(Integer.reverseBytes(frecuencia * 2))
            out.writeShort(java.lang.Short.reverseBytes(2.toShort()).toInt())
            out.writeShort(java.lang.Short.reverseBytes(16.toShort()).toInt())
            out.writeBytes("data")
            out.writeInt(Integer.reverseBytes(datos.size))
            out.write(datos)
        }
    }

    /** Cambia la frecuencia de muestreo por interpolación lineal. */
    fun remuestrear(muestras: FloatArray, desde: Int, hasta: Int): FloatArray {
        if (desde == hasta || muestras.isEmpty()) return muestras
        val nuevoLargo = (muestras.size.toLong() * hasta / desde).toInt().coerceAtLeast(1)
        val salida = FloatArray(nuevoLargo)
        val paso = desde.toDouble() / hasta
        for (i in 0 until nuevoLargo) {
            val x = i * paso
            val a = x.toInt()
            val b = (a + 1).coerceAtMost(muestras.size - 1)
            val f = (x - a).toFloat()
            salida[i] = muestras[a] * (1f - f) + muestras[b] * f
        }
        return salida
    }

    private fun intLe(b: ByteArray, p: Int): Int =
        (b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8) or
            ((b[p + 2].toInt() and 0xFF) shl 16) or ((b[p + 3].toInt() and 0xFF) shl 24)

    private fun shortLe(b: ByteArray, p: Int): Short =
        (((b[p].toInt() and 0xFF) or ((b[p + 1].toInt() and 0xFF) shl 8))).toShort()

    private fun floatLe(b: ByteArray, p: Int): Float = java.lang.Float.intBitsToFloat(intLe(b, p))
}

package com.tux.assistant.voz.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Checks the voice maths on the JVM, without a phone. */
class ProcesadorTest {

    private val sr = Analisis.SR

    /** A voice-like signal: a 220 Hz fundamental with two harmonics. */
    private fun vozArtificial(segundos: Float, tono: Float = 220f): FloatArray {
        val total = (segundos * sr).toInt()
        return FloatArray(total) { i ->
            val t = i.toFloat() / sr
            (0.5f * sin(2 * PI * tono * t) +
                0.3f * sin(2 * PI * tono * 2 * t) +
                0.2f * sin(2 * PI * tono * 3 * t)).toFloat()
        }
    }

    @Test
    fun mideElTono() {
        val perfil = Analisis.analizar(vozArtificial(1f))
        assertTrue("debe detectar voz", perfil.valido)
        assertEquals(220f, perfil.tono, 12f)
    }

    @Test
    fun cambiaElTonoYConservaLaDuracion() {
        val original = vozArtificial(1.5f)
        val agudo = Procesador.cambiarTono(original, 1.5f)

        val margen = original.size * 0.06f
        assertTrue(
            "la duración cambia demasiado: ${agudo.size} frente a ${original.size}",
            abs(agudo.size - original.size) <= margen,
        )
        val perfil = Analisis.analizar(agudo)
        assertTrue("debe detectar voz en la salida", perfil.valido)
        assertEquals(330f, perfil.tono, 30f)
    }

    @Test
    fun elAjusteHaciaTuVozLedecercaDeTuPerfil() {
        val original = vozArtificial(1.5f)
        val mio = PerfilVoz(tono = 150f, inclinacion = -9f, brillo = 900f)
        val salida = Procesador.aplicar(original, mio)

        assertTrue(
            "la duración cambia demasiado",
            abs(salida.size - original.size) <= original.size / 20,
        )
        val perfil = Analisis.analizar(salida)
        assertTrue("debe detectar voz", perfil.valido)
        assertEquals(150f, perfil.tono, 18f)
    }

    @Test
    fun elWavSeLeeYSeEscribeIgual() {
        val muestras = vozArtificial(0.5f)
        val archivo = java.io.File.createTempFile("tux", ".wav")
        try {
            Wav.escribir(archivo, muestras, sr)
            val leido = Wav.leer(archivo) ?: throw AssertionError("no pude leer el WAV que escribí")
            assertTrue("frecuencia ${leido.frecuencia}", leido.frecuencia == sr)
            assertTrue("muestras ${leido.muestras.size}", leido.muestras.size == muestras.size)
            assertTrue("valor", abs(leido.muestras[1000] - muestras[1000]) < 0.001f)
        } finally {
            archivo.delete()
        }
    }
}

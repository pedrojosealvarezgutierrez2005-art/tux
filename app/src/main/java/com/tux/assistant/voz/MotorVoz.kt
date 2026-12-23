package com.tux.assistant.voz

import android.content.Context
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.tux.assistant.voz.dsp.Analisis
import com.tux.assistant.voz.dsp.PerfilVoz
import com.tux.assistant.voz.dsp.Procesador
import com.tux.assistant.voz.dsp.Wav
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * El motor de voz propio de Tux. Pide el texto al motor de voz del sistema, toma el audio en
 * crudo, lo transforma hacia el perfil de la voz del usuario (tono e inclinación del espectro)
 * y lo reproduce. Todo pasa en el teléfono.
 */
class MotorVoz(private val contexto: Context) {

    private val app = contexto.applicationContext
    private var motor: TextToSpeech? = null
    private var listo = false
    private var reproductor: MediaPlayer? = null
    private var espera: CountDownLatch? = null
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trabajo: Job? = null

    /** Sintetiza y reproduce. Devuelve false si el motor del sistema no está disponible. */
    fun hablar(
        texto: String,
        perfil: PerfilVoz,
        alEmpezar: () -> Unit,
        alTerminar: () -> Unit,
    ): Boolean {
        if (!iniciar()) return false
        val limpio = texto.trim()
        if (limpio.isEmpty()) return false
        detener()
        trabajo = alcance.launch {
            val crudo = File(app.cacheDir, "tux_tts_${System.currentTimeMillis()}.wav")
            var salida = crudo
            if (sintetizar(limpio, crudo)) {
                val leido = Wav.leer(crudo)
                if (leido != null) {
                    val audio = if (leido.frecuencia != Analisis.SR) {
                        Wav.remuestrear(leido.muestras, leido.frecuencia, Analisis.SR)
                    } else {
                        leido.muestras
                    }
                    val mio = File(app.cacheDir, "tux_yo_${System.currentTimeMillis()}.wav")
                    Wav.escribir(mio, Procesador.aplicar(audio, perfil), Analisis.SR)
                    crudo.delete()
                    salida = mio
                }
            }
            withContext(Dispatchers.Main) { reproducir(salida, alEmpezar, alTerminar) }
        }
        return true
    }

    fun detener() {
        trabajo?.cancel()
        trabajo = null
        runCatching { reproductor?.stop() }
        runCatching { reproductor?.release() }
        reproductor = null
        motor?.stop()
    }

    fun cerrar() {
        detener()
        alcance.launch { }
        runCatching { motor?.shutdown() }
        motor = null
        listo = false
    }

    private fun iniciar(): Boolean {
        if (listo) return true
        if (motor == null) {
            val esperaInicio = CountDownLatch(1)
            motor = TextToSpeech(app) { estado ->
                listo = estado == TextToSpeech.SUCCESS
                if (listo) {
                    motor?.language = Locale("es", "ES")
                    motor?.setSpeechRate(1.0f)
                    motor?.setPitch(1.0f)
                    motor?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) {
                            espera?.countDown()
                        }

                        @Deprecated("Motores antiguos")
                        override fun onError(utteranceId: String?) {
                            espera?.countDown()
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            espera?.countDown()
                        }
                    })
                }
                esperaInicio.countDown()
            }
            runCatching { esperaInicio.await(3, TimeUnit.SECONDS) }
        }
        return listo
    }

    private fun sintetizar(texto: String, archivo: File): Boolean {
        val tts = motor ?: return false
        runCatching { archivo.delete() }
        val bloqueo = CountDownLatch(1)
        espera = bloqueo
        val id = UUID.randomUUID().toString()
        val codigo = tts.synthesizeToFile(texto.take(1_200), Bundle(), archivo, id)
        if (codigo != TextToSpeech.SUCCESS) {
            espera = null
            return false
        }
        val termino = runCatching { bloqueo.await(25, TimeUnit.SECONDS) }.getOrDefault(false)
        espera = null
        return termino && archivo.exists() && archivo.length() > 44
    }

    private fun reproducir(archivo: File, alEmpezar: () -> Unit, alTerminar: () -> Unit) {
        val resultado = runCatching {
            val player = MediaPlayer()
            player.setDataSource(archivo.absolutePath)
            player.prepare()
            player.setOnCompletionListener { terminar(archivo, alTerminar) }
            player.setOnErrorListener { _, _, _ ->
                terminar(archivo, alTerminar)
                true
            }
            reproductor = player
            player.start()
        }
        if (resultado.isSuccess) alEmpezar() else terminar(archivo, alTerminar)
    }

    private fun terminar(archivo: File, alTerminar: () -> Unit) {
        runCatching { reproductor?.release() }
        reproductor = null
        runCatching { archivo.delete() }
        alTerminar()
    }
}

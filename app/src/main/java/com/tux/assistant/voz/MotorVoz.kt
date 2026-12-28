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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Splits a long text into blocks of at most [max] characters without cutting words, so the
 * engine reads all of it instead of dropping what comes after the limit.
 */
internal fun trocearTexto(texto: String, max: Int = 1_200): List<String> {
    val out = mutableListOf<String>()
    val actual = StringBuilder()
    for (palabra in texto.split(Regex("\\s+"))) {
        if (palabra.isEmpty()) continue
        var resto = palabra
        while (resto.length > max) {
            if (actual.isNotEmpty()) {
                out.add(actual.toString()); actual.clear()
            }
            out.add(resto.take(max))
            resto = resto.substring(max)
        }
        if (actual.isNotEmpty() && actual.length + 1 + resto.length > max) {
            out.add(actual.toString()); actual.clear()
        }
        if (actual.isNotEmpty()) actual.append(' ')
        actual.append(resto)
    }
    if (actual.isNotEmpty()) out.add(actual.toString())
    return out.ifEmpty { listOf(texto) }
}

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
            val temporales = mutableListOf<File>()
            var empezo = false
            try {
                for (trozo in trocearTexto(limpio)) {
                    val archivo = preparar(trozo, perfil, temporales) ?: continue
                    if (!empezo) {
                        empezo = true
                        withContext(Dispatchers.Main) { alEmpezar() }
                    }
                    reproducirYEsperar(archivo)
                    runCatching { archivo.delete() }
                }
            } finally {
                // A new order or stop() cancels this job: never leave WAV files in the cache.
                temporales.forEach { runCatching { it.delete() } }
            }
            if (empezo) withContext(Dispatchers.Main) { alTerminar() }
        }
        return true
    }

    /** One block of text, processed toward the user's voice. Null if the engine failed. */
    private fun preparar(trozo: String, perfil: PerfilVoz, temporales: MutableList<File>): File? {
        val crudo = File(app.cacheDir, "tux_tts_${System.currentTimeMillis()}.wav")
        temporales.add(crudo)
        if (!sintetizar(trozo, crudo)) return null
        val leido = Wav.leer(crudo) ?: return crudo
        val audio = if (leido.frecuencia != Analisis.SR) {
            Wav.remuestrear(leido.muestras, leido.frecuencia, Analisis.SR)
        } else {
            leido.muestras
        }
        val mio = File(app.cacheDir, "tux_yo_${System.currentTimeMillis()}.wav")
        temporales.add(mio)
        Wav.escribir(mio, Procesador.aplicar(audio, perfil), Analisis.SR)
        runCatching { crudo.delete() }
        return mio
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

    /** Plays one block and waits until it ends, the player fails or the job is cancelled. */
    private suspend fun reproducirYEsperar(archivo: File) = suspendCancellableCoroutine<Boolean> { cont ->
        val resultado = runCatching {
            val player = MediaPlayer()
            player.setDataSource(archivo.absolutePath)
            player.prepare()
            player.setOnCompletionListener {
                runCatching { player.release() }
                if (reproductor === player) reproductor = null
                if (cont.isActive) cont.resume(true)
            }
            player.setOnErrorListener { _, _, _ ->
                runCatching { player.release() }
                if (reproductor === player) reproductor = null
                if (cont.isActive) cont.resume(false)
                true
            }
            reproductor = player
            player.start()
        }
        if (resultado.isFailure && cont.isActive) cont.resume(false)
    }
}

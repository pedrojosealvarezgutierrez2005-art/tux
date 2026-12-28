package com.tux.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Microphone input. It prefers the offline recognizer, so audio stays on the phone when possible.
 * It also has a hands-free mode: it listens again and again and waits for "Hey Tux".
 */
class Listener(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())

    private val _listening = MutableStateFlow(false)
    val listening: StateFlow<Boolean> = _listening.asStateFlow()

    private val _partial = MutableStateFlow("")
    val partial: StateFlow<String> = _partial.asStateFlow()

    private val _manosLibres = MutableStateFlow(false)
    val manosLibres: StateFlow<Boolean> = _manosLibres.asStateFlow()

    private var continuo = false
    private var despierto = false

    /** First try offline. If that fails, ask the engine once with internet. */
    private var sinConexion = true
    private var reintento = false
    private var alComando: ((String) -> Unit)? = null
    private var alFallo: ((String) -> Unit)? = null

    /** True when the phone has a speech recognition engine installed. */
    fun disponible(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(onResult: (String) -> Unit, onError: (String) -> Unit) {
        detenerManosLibres()
        if (!disponible()) {
            onError("Este teléfono no tiene reconocimiento de voz. Abre Ajustes → Voz y instala uno.")
            return
        }
        sinConexion = true
        reintento = false
        handler.post {
            stop()
            escuchar(unaVez = true, onResult = onResult, onError = onError)
        }
    }

    /** One-shot listening, reused by the hands-free loop. */
    private fun escuchar(unaVez: Boolean, onResult: (String) -> Unit, onError: (String) -> Unit) {
        val creado = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = creado
        creado.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _listening.value = true
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _listening.value = false
            }

            override fun onError(error: Int) {
                _listening.value = false
                if (continuo) {
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        detenerManosLibres()
                        alFallo?.invoke(errorText(error))
                    } else {
                        reiniciar()
                    }
                } else if (sinConexion && !reintento && puedeReintentar(error)) {
                    // Some phones have no Spanish offline pack: try again with the online engine.
                    sinConexion = false
                    reintento = true
                    runCatching { recognizer?.destroy() }
                    recognizer = null
                    handler.postDelayed({
                        escuchar(unaVez = true, onResult = onResult, onError = onError)
                    }, 300)
                } else {
                    onError(errorText(error))
                }
            }

            override fun onResults(results: Bundle?) {
                _listening.value = false
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                _partial.value = ""
                if (continuo) {
                    val limpio = text.trim()
                    if (limpio.isNotBlank()) {
                        if (despierto) {
                            despierto = false
                            alComando?.invoke(limpio)
                        } else {
                            val resto = sinPalabraClave(limpio)
                            if (resto != null) {
                                if (resto.isNotBlank()) alComando?.invoke(resto) else despierto = true
                            }
                        }
                    }
                    reiniciar()
                } else {
                    if (text.isBlank()) onError("No te escuché. Inténtalo otra vez.") else onResult(text)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.let { _partial.value = it }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, sinConexion)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (continuo) {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1000L)
            }
        }
        runCatching { creado.startListening(intent) }.onFailure {
            if (!unaVez && continuo) reiniciar() else onError("No pude abrir el micrófono.")
        }
    }

    private fun puedeReintentar(error: Int): Boolean = error == SpeechRecognizer.ERROR_NETWORK ||
        error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
        error == SpeechRecognizer.ERROR_SERVER ||
        error == SpeechRecognizer.ERROR_CLIENT

    private fun reiniciar() {
        if (!continuo) return
        runCatching { recognizer?.destroy() }
        recognizer = null
        handler.postDelayed({
            if (continuo) escuchar(unaVez = false, onResult = {}, onError = {})
        }, 400)
    }

    /** Starts the hands-free loop. It calls [onComando] with what comes after "Hey Tux". */
    fun iniciarManosLibres(onComando: (String) -> Unit, onError: (String) -> Unit) {
        if (!disponible()) {
            onError("Este teléfono no tiene reconocimiento de voz. Abre Ajustes → Voz y instala uno.")
            return
        }
        detenerManosLibres()
        continuo = true
        despierto = false
        sinConexion = true
        reintento = false
        alComando = onComando
        alFallo = onError
        _manosLibres.value = true
        handler.post {
            stop()
            escuchar(unaVez = false, onResult = {}, onError = onError)
        }
    }

    fun detenerManosLibres() {
        continuo = false
        despierto = false
        _manosLibres.value = false
        alComando = null
        runCatching { recognizer?.destroy() }
        recognizer = null
        _listening.value = false
        _partial.value = ""
    }

    fun stop() {
        handler.post {
            _listening.value = false
            recognizer?.destroy()
            recognizer = null
        }
    }

    /**
     * Null when [texto] has no wake word. Otherwise, the words after the wake word, which can
     * be empty when the user only said "Hey Tux".
     */
    private fun sinPalabraClave(texto: String): String? {
        val bajo = texto.lowercase(Locale.getDefault())
        val claves = listOf("hey tux", "oye tux", "hola tux", "hey, tux", "eh tux", "tux")
        val clave = claves.firstOrNull { bajo.contains(it) } ?: return null
        val corte = bajo.indexOf(clave) + clave.length
        return texto.substring(corte).trim().trimStart(',', '.', ':', ';', ' ').trim()
    }

    private fun errorText(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH -> "No entendí lo que dijiste."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No escuché nada."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta el permiso del micrófono."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "Sin conexión para la voz. Instala el paquete de español sin conexión en Ajustes de voz."
        else -> "Error de voz ($code)."
    }
}

/** Language tag helper, kept here so both voice classes agree. */
internal val spanishLocale: Locale = Locale("es", "ES")

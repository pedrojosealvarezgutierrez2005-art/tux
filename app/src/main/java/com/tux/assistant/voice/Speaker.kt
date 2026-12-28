package com.tux.assistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.tux.assistant.voz.MotorVoz
import com.tux.assistant.voz.dsp.PerfilVoz
import com.tux.assistant.voz.trocearTexto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * The voice of Tux. When there are samples of your voice, Tux speaks with [MotorVoz]: it takes
 * the audio of the system voice and changes it toward your tone and timbre. Without samples it
 * uses the system voice directly.
 */
class Speaker(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("tux_voz", Context.MODE_PRIVATE)
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    @Volatile
    private var restantes = 0
    private val motorPropio = MotorVoz(app)

    /** Your measured voice profile, or null when there are no samples yet. Set by the view model. */
    var perfil: (() -> PerfilVoz?)? = null

    var usarMiVoz: Boolean
        get() = prefs.getBoolean("mi_voz", true)
        set(value) {
            prefs.edit().putBoolean("mi_voz", value).apply()
        }

    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    fun init() {
        if (engine != null) return
        engine = TextToSpeech(app) { status ->
            ready = status == TextToSpeech.SUCCESS
            _available.value = ready
            if (ready) {
                engine?.language = Locale("es", "ES")
                engine?.setSpeechRate(1.0f)
                engine?.setPitch(1.0f)
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _speaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        // A long text goes in several blocks: only the last one ends the speech.
                        restantes = (restantes - 1).coerceAtLeast(0)
                        if (restantes == 0) _speaking.value = false
                    }

                    @Deprecated("Kept for old engines")
                    override fun onError(utteranceId: String?) {
                        _speaking.value = false
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _speaking.value = false
                    }
                })
                pending?.let { text ->
                    pending = null
                    speak(text)
                }
            }
        }
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        init()
        if (!ready) {
            pending = clean
            return
        }

        val mio = if (usarMiVoz) perfil?.invoke() else null
        if (mio != null && mio.valido) {
            engine?.stop()
            _speaking.value = true
            val empezado = motorPropio.hablar(
                clean,
                mio,
                alEmpezar = { _speaking.value = true },
                alTerminar = { _speaking.value = false },
            )
            if (empezado) return
            _speaking.value = false
        }

        // Long answers are read in blocks of 1200 characters, not cut at 1200.
        val trozos = trocearTexto(clean)
        restantes = trozos.size
        trozos.forEachIndexed { i, trozo ->
            engine?.speak(
                trozo,
                if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                UUID.randomUUID().toString(),
            )
        }
    }

    fun stop() {
        motorPropio.detener()
        restantes = 0
        engine?.stop()
        _speaking.value = false
    }

    fun shutdown() {
        motorPropio.cerrar()
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
    }
}

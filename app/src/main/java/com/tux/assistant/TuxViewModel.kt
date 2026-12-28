package com.tux.assistant

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tux.assistant.core.BrainState
import com.tux.assistant.core.ModelStore
import com.tux.assistant.core.Ordenes
import com.tux.assistant.core.Registro
import com.tux.assistant.launcher.TuxMood
import com.tux.assistant.voice.Listener
import com.tux.assistant.voice.Speaker
import com.tux.assistant.voice.VoiceProfile
import com.tux.assistant.voz.dsp.PerfilVoz
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Msg(val fromUser: Boolean, val text: String)

class TuxViewModel(app: Application) : AndroidViewModel(app) {

    private val tux = app as TuxApp

    val brain = tux.brain
    val pairing = tux.pairing
    val server = tux.server
    val speaker = Speaker(app)
    val listener = Listener(app)
    val voiceProfile = VoiceProfile(app)

    var messages by mutableStateOf(listOf<Msg>())
        private set

    var streaming by mutableStateOf("")
        private set

    var busy by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)

    var recording by mutableStateOf(false)
        private set

    var recordLevel by mutableFloatStateOf(0f)
        private set

    var recordingPrompt by mutableStateOf("")
        private set

    /** The measured profile of your voice. Null when there are no samples. */
    var perfilVoz by mutableStateOf<PerfilVoz?>(null)
        private set

    /** True when Tux speaks with your measured voice instead of the plain system voice. */
    var usarMiVoz by mutableStateOf(speaker.usarMiVoz)
        private set

    /** Goes up after each recording, so the screen shows the new sample. */
    var voiceRevision by mutableIntStateOf(0)
        private set

    /** Hands-free mode: Tux keeps the microphone open and waits for "Hey Tux". */
    var manosLibres by mutableStateOf(false)
        private set

    /** The GGUF files already copied into the app. */
    var modelos by mutableStateOf<List<java.io.File>>(emptyList())
        private set

    fun refrescarModelos() {
        modelos = ModelStore.modelos(getApplication())
    }

    /** Chooses a model and loads it again. */
    fun usarModelo(file: java.io.File) {
        ModelStore.elegir(getApplication(), file)
        refrescarModelos()
        recargarModelo()
    }

    fun borrarModelo(file: java.io.File) {
        modelos = ModelStore.borrarAhora(getApplication(), file)
        recargarModelo()
    }

    fun activarManosLibres(activo: Boolean) {
        manosLibres = activo
        getApplication<Application>().getSharedPreferences("tux_voz", Application.MODE_PRIVATE)
            .edit().putBoolean("manos_libres", activo).apply()
        if (activo) {
            listener.iniciarManosLibres(
                onComando = { texto -> send(texto) },
                onError = { message ->
                    manosLibres = false
                    error = message
                },
            )
        } else {
            listener.detenerManosLibres()
        }
    }

    init {
        speaker.perfil = { voiceProfile.perfil() }
        perfilVoz = voiceProfile.perfil()
        speaker.init()
        refrescarModelos()
        if (getApplication<Application>().getSharedPreferences("tux_voz", Application.MODE_PRIVATE)
                .getBoolean("manos_libres", false)
        ) {
            viewModelScope.launch {
                kotlinx.coroutines.delay(1500)
                if (!brain.isReady) return@launch
                activarManosLibres(true)
            }
        }
        viewModelScope.launch {
            if (perfilVoz == null) {
                val base = withContext(Dispatchers.IO) { voiceProfile.sembrarBase() }
                if (base != null) {
                    perfilVoz = base
                    voiceRevision++
                }
            }
        }
        // A big model on a small phone is what made Tux hang on "cargando modelo".
        // With 4 GB of RAM, only a small model starts by itself; a big one waits
        // for the user to press "Cargar modelo".
        val modelo = ModelStore.actual(app)
        val ramGb = runCatching {
            val info = android.app.ActivityManager.MemoryInfo()
            (app.getSystemService(Application.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(info)
            info.totalMem / (1024L * 1024L * 1024L)
        }.getOrDefault(4L)
        if (modelo != null && (ramGb >= 6L || modelo.length() <= 1_500_000_000L)) {
            viewModelScope.launch { brain.load() }
        }
    }

    fun cambiarMiVoz(activo: Boolean) {
        usarMiVoz = activo
        speaker.usarMiVoz = activo
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || busy) return
        messages = messages + Msg(fromUser = true, text = clean)
        TuxMood.marcarUso(getApplication())
        streaming = ""
        busy = true
        viewModelScope.launch {
            try {
                // A 0.5B model cannot call tools, so clear orders run here first.
                val directa = withContext(Dispatchers.IO) { Ordenes(getApplication()).responder(clean) }
                val reply = directa ?: brain.ask(clean) { partial -> streaming = partial }
                if (reply.isNotBlank()) {
                    messages = messages + Msg(fromUser = false, text = reply)
                    speaker.speak(reply)
                } else {
                    error = "No obtuve respuesta del modelo."
                }
            } catch (t: Throwable) {
                Registro.fallo(getApplication(), t)
                error = t.message ?: "Error del modelo."
            } finally {
                streaming = ""
                busy = false
            }
        }
    }

    fun listen() {
        error = null
        if (manosLibres) listener.detenerManosLibres()
        listener.start(
            onResult = { text -> send(text) },
            onError = { message -> error = message },
        )
    }

    fun stopListening() = listener.stop()

    fun newChat() {
        viewModelScope.launch {
            brain.newChat()
            messages = emptyList()
            streaming = ""
            speaker.stop()
        }
    }

    fun loadModel() {
        viewModelScope.launch { brain.load() }
    }

    /** Copies the GGUF the user picked and loads it. Calls [onDone] with the error, if any. */
    fun importarModelo(uri: android.net.Uri, nombre: String?, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val fallo = try {
                ModelStore.importar(getApplication(), uri, nombre)
                null
            } catch (t: Throwable) {
                Registro.fallo(getApplication(), t)
                t.message ?: "No pude copiar el modelo."
            }
            refrescarModelos()
            if (fallo == null) {
                brain.recargar()
                brain.load()
            }
            onDone(fallo)
        }
    }

    /** Loads the model again from the file it already has. */
    fun recargarModelo() {
        viewModelScope.launch {
            brain.recargar()
            brain.load()
        }
    }

    fun speak(text: String) = speaker.speak(text)

    fun recordSample(seconds: Int = 20) {
        if (recording) return
        val frase = voiceProfile.nextPrompt()
        recordingPrompt = frase
        recording = true
        error = null
        viewModelScope.launch {
            try {
                val file = voiceProfile.record(seconds, frase) { level -> recordLevel = level }
                if (file == null) {
                    error = "No pude grabar. Revisa el micrófono."
                } else {
                    perfilVoz = withContext(Dispatchers.IO) { voiceProfile.recalcularPerfil() }
                    if (perfilVoz == null) error = "No entendí la muestra. Graba otra vez, más cerca del micrófono."
                }
            } catch (t: Throwable) {
                error = "Error al grabar: ${t.message}"
            } finally {
                recording = false
                recordingPrompt = ""
                recordLevel = 0f
                voiceRevision++
            }
        }
    }

    val modelState: BrainState get() = brain.state.value

    fun showError(message: String) {
        error = message
    }

    override fun onCleared() {
        listener.detenerManosLibres()
        listener.stop()
        speaker.shutdown()
        super.onCleared()
    }
}

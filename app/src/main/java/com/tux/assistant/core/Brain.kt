package com.tux.assistant.core

import android.app.ActivityManager
import android.content.Context
import com.tux.assistant.BuildConfig
import com.suhel.llamabro.ContextSize
import com.suhel.llamabro.DeviceKind
import com.suhel.llamabro.DevicePolicy
import com.suhel.llamabro.LlamaBro
import com.suhel.llamabro.LoadProgress
import com.suhel.llamabro.Model
import com.suhel.llamabro.ModelSource
import com.suhel.llamabro.chat.Message
import com.suhel.llamabro.conversation.Conversation
import com.suhel.llamabro.conversation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

sealed interface BrainState {
    data object Idle : BrainState
    data class Loading(val message: String) : BrainState
    data object Ready : BrainState
    data class Failed(val message: String) : BrainState
}

/**
 * One local model, one conversation, one tool loop. This is the only class that
 * talks to the llama.cpp SDK, so the rest of the app never depends on it.
 */
class Brain(private val ctx: Context) {

    companion object {
        /** The file that the build can put inside the APK, when the build asks for it. */
        private const val MODELO_ASSET = "Qwen3-1.7B-Q4_K_M.gguf"

        /** A small phone can take a minute or two; after this, tell the user instead of waiting. */
        private const val LOAD_TIMEOUT_MS = 180_000L
    }

    private val llama: LlamaBro by lazy { LlamaBro.create(ctx) }
    private val mutex = Mutex()

    private var model: Model? = null
    private var chat: Conversation? = null

    private val _state = MutableStateFlow<BrainState>(BrainState.Idle)
    val state: StateFlow<BrainState> = _state.asStateFlow()

    val isReady: Boolean get() = chat != null

    /** Total RAM of the phone, to pick a context the phone can hold. */
    private fun ramTotalGb(): Long = runCatching {
        val info = ActivityManager.MemoryInfo()
        (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        info.totalMem / (1024L * 1024L * 1024L)
    }.getOrDefault(4L)

    suspend fun load() = mutex.withLock {
        if (chat != null) return@withLock
        _state.value = BrainState.Loading("Buscando el modelo…")
        try {
            // The user's own GGUF wins. The APK only carries a model on request.
            val local = ModelStore.actual(ctx)?.absolutePath ?: modeloEmpaquetado()
            if (local == null) {
                _state.value = BrainState.Failed(
                    "No hay modelo. Abre Ajustes → Modelo local y elige tu archivo GGUF.",
                )
                return@withLock
            }
            // A 4 GB phone cannot hold 4096 tokens of a 1.7B model next to Android.
            // The context shrinks on small phones instead of being killed by the system.
            val contexto = if (ramTotalGb() >= 6L) 4096 else 2048
            val modelo = File(local)
            Registro.anotar(
                ctx,
                "Cargando ${modelo.name} (${modelo.length() / (1024 * 1024)} MB), " +
                    "RAM ${ramTotalGb()} GB, contexto $contexto",
            )
            val loaded = withTimeoutOrNull(LOAD_TIMEOUT_MS) {
                llama.loadModel(
                    source = ModelSource.file(local),
                    onProgress = { progress ->
                        _state.value = BrainState.Loading(
                            when (progress) {
                                is LoadProgress.Fetching -> "Descargando el modelo…"
                                is LoadProgress.Loading -> "Cargando el modelo… (${File(local).name})"
                            },
                        )
                    },
                ) {
                    // Tool results are capped at 2000 characters so the history fits here.
                    contextSize = ContextSize.UpTo(contexto)
                    // MediaTek GPUs are not tested with llama.cpp, so stay on the CPU.
                    devicePolicy = DevicePolicy.Only(DeviceKind.Cpu)
                }
            }
            if (loaded == null) {
                Registro.anotar(ctx, "El modelo no cargó en $LOAD_TIMEOUT_MS ms")
                _state.value = BrainState.Failed(
                    "El modelo tardó demasiado en cargar. Prueba uno más pequeño (Qwen2.5 0.5B Q4) " +
                        "o cierra otras apps y pulsa Reintentar.",
                )
                return@withLock
            }
            model = loaded
            chat = newConversation(loaded)
            _state.value = BrainState.Ready
            Registro.anotar(ctx, "Modelo listo")
        } catch (t: Throwable) {
            Registro.fallo(ctx, t)
            _state.value = BrainState.Failed(t.message ?: t::class.java.simpleName)
        }
    }

    /**
     * Copies the model that comes inside the APK to app storage once, because
     * llama.cpp reads it as a normal file. Returns null when the APK has no model.
     */
    private suspend fun modeloEmpaquetado(): String? {
        if (!BuildConfig.MODELO_EMPAQUETADO) return null
        return withContext(Dispatchers.IO) {
            val dir = File(ctx.filesDir, "modelo").apply { mkdirs() }
            val destino = File(dir, MODELO_ASSET)
            if (destino.length() > 1_000_000L) return@withContext destino.absolutePath

            _state.value = BrainState.Loading("Preparando el modelo…")
            val temporal = File(dir, "$MODELO_ASSET.part")
            temporal.delete()
            val total = runCatching { ctx.assets.openFd(MODELO_ASSET).use { it.length } }.getOrDefault(0L)
            ctx.assets.open(MODELO_ASSET).use { entrada ->
                temporal.outputStream().use { salida ->
                    val buffer = ByteArray(1 shl 20)
                    var copiado = 0L
                    var leido: Int
                    while (entrada.read(buffer).also { leido = it } > 0) {
                        salida.write(buffer, 0, leido)
                        copiado += leido
                        if (total > 0L) {
                            val porcentaje = (copiado * 100 / total).toInt()
                            _state.value = BrainState.Loading("Preparando el modelo… $porcentaje%")
                        }
                    }
                    salida.flush()
                }
            }
            if (!temporal.renameTo(destino)) {
                temporal.copyTo(destino, overwrite = true)
                temporal.delete()
            }
            destino.absolutePath
        }
    }

    private fun newConversation(m: Model): Conversation =
        m.conversation(system = Personality.systemPrompt()) {
            autoCompact = true
            ToolRegistry(ctx).register(this)
        }

    suspend fun newChat() = mutex.withLock {
        val m = model ?: return@withLock
        chat = newConversation(m)
    }

    /**
     * Sends [text] and streams the answer through [onDelta]. The tool loop runs
     * inside the SDK: tools are called, their results appended and the model is
     * asked again until it answers.
     */
    suspend fun ask(text: String, onDelta: (String) -> Unit = {}): String = mutex.withLock {
        val conversation = chat ?: throw IllegalStateException(
            "El modelo local todavía no está cargado. Abre Ajustes y pulsa Cargar modelo.",
        )
        coroutineScope {
            val watcher = launch {
                conversation.reply.collect { reply -> reply?.content?.let(onDelta) }
            }
            try {
                conversation.send(text).collect { }
            } finally {
                watcher.cancel()
            }
            val fromReply = conversation.reply.value?.content
            val fromHistory = (conversation.messages.value.lastOrNull() as? Message.Assistant)?.content
            (fromReply ?: fromHistory ?: "").trim()
        }
    }

    /** Drops the loaded model, so the next load() can pick a new file. */
    suspend fun recargar() = mutex.withLock {
        model?.close()
        model = null
        chat = null
        _state.value = BrainState.Idle
    }

    fun close() {
        model?.close()
        model = null
        chat = null
    }
}

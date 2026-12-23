package com.tux.assistant.core

import android.content.Context
import com.suhel.llamabro.ContextSize
import com.suhel.llamabro.DeviceKind
import com.suhel.llamabro.DevicePolicy
import com.suhel.llamabro.LlamaBro
import com.suhel.llamabro.LoadProgress
import com.suhel.llamabro.Model
import com.suhel.llamabro.chat.Message
import com.suhel.llamabro.conversation.Conversation
import com.suhel.llamabro.conversation
import com.suhel.llamabro.hub.LlamaBroHub
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
        /** Qwen3 1.7B in Q4: the best tool caller that fits a 4 GB phone. */
        const val DEFAULT_MODEL = "unsloth/Qwen3-1.7B-GGUF:Q4_K_M"
    }

    private val llama: LlamaBro by lazy { LlamaBro.create(ctx) }
    private val hub: LlamaBroHub by lazy { LlamaBroHub.create(ctx) }
    private val mutex = Mutex()

    private var model: Model? = null
    private var chat: Conversation? = null

    private val _state = MutableStateFlow<BrainState>(BrainState.Idle)
    val state: StateFlow<BrainState> = _state.asStateFlow()

    val isReady: Boolean get() = chat != null

    suspend fun load(modelRef: String = DEFAULT_MODEL) = mutex.withLock {
        if (chat != null) return@withLock
        _state.value = BrainState.Loading("Buscando el modelo…")
        try {
            val loaded = llama.loadModel(
                source = hub.model(modelRef),
                onProgress = { progress ->
                    _state.value = BrainState.Loading(
                        when (progress) {
                            is LoadProgress.Fetching -> "Descargando el modelo…"
                            is LoadProgress.Loading -> "Cargando el modelo…"
                        },
                    )
                },
            ) {
                // Fixed and small: the phone has 4 GB and Android keeps the rest.
                contextSize = ContextSize.UpTo(4096)
                // MediaTek GPUs are not tested with llama.cpp, so stay on the CPU.
                devicePolicy = DevicePolicy.Only(DeviceKind.Cpu)
            }
            model = loaded
            chat = newConversation(loaded)
            _state.value = BrainState.Ready
        } catch (t: Throwable) {
            _state.value = BrainState.Failed(t.message ?: t::class.java.simpleName)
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

    fun close() {
        model?.close()
        model = null
        chat = null
    }
}

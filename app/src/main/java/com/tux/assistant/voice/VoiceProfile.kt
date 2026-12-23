package com.tux.assistant.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import kotlin.coroutines.coroutineContext

/**
 * The user's own voice. Tux records clean samples here. A cloned voice engine
 * (Piper or ZipVoice through sherpa-onnx) reads the folder and turns the samples
 * into one model file, `tux_voz.onnx`, next to them.
 *
 * Each sample is a 24 kHz mono WAV plus a text file with the exact phrase that
 * was read. Zero-shot engines (ZipVoice, PocketTTS) need the audio and its text
 * together.
 */
class VoiceProfile(context: Context) {

    private val dir = File(context.filesDir, "voz").apply { mkdirs() }

    fun samples(): List<File> =
        dir.listFiles { file -> file.extension == "wav" }?.sortedBy { it.name } ?: emptyList()

    fun model(): File? = File(dir, "tux_voz.onnx").takeIf { it.exists() }

    fun prompts(): List<String> = listOf(
        "Hola Tux, soy yo. Esta es mi voz normal, hablando despacio y claro.",
        "Ayer caminé por el parque con mis amigos y hablamos de muchas cosas.",
        "Uno, dos, tres, cuatro, cinco. Ahora cuento del seis al diez.",
        "Me gusta despertarme temprano, tomar café y revisar las noticias del día.",
        "¿Puedes apagar la luz, poner una alarma y buscar el tiempo de mañana?",
    )

    /** Phrases that already have a recording, saved next to the WAV files. */
    fun recordedPrompts(): Set<String> =
        dir.listFiles { file -> file.extension == "txt" }
            ?.mapNotNull { runCatching { it.readText().trim() }.getOrNull() }
            ?.toSet()
            ?: emptySet()

    /** The next phrase to read: the first one without a recording. */
    fun nextPrompt(): String = prompts().firstOrNull { it !in recordedPrompts() } ?: prompts().first()

    suspend fun record(
        seconds: Int,
        prompt: String = nextPrompt(),
        onLevel: (Float) -> Unit = {},
    ): File? = withContext(Dispatchers.IO) {
        val sampleRate = SAMPLE_RATE
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) return@withContext null
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBuffer * 4,
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return@withContext null
        }

        val stamp = System.currentTimeMillis()
        val file = File(dir, "muestra_$stamp.wav")
        val pcm = ArrayList<Short>(sampleRate * seconds)
        val buffer = ShortArray(2048)
        recorder.startRecording()
        val target = sampleRate.toLong() * seconds
        try {
            while (pcm.size < target) {
                coroutineContext.ensureActive()
                val read = recorder.read(buffer, 0, buffer.size)
                if (read > 0) {
                    var peak = 0
                    for (i in 0 until read) {
                        pcm.add(buffer[i])
                        val value = kotlin.math.abs(buffer[i].toInt())
                        if (value > peak) peak = value
                    }
                    onLevel((peak / 32768f).coerceIn(0f, 1f))
                }
            }
        } finally {
            recorder.stop()
            recorder.release()
        }

        writeWav(file, pcm.toShortArray(), sampleRate)
        // The text goes with the audio: a cloning engine needs the exact words.
        runCatching { File(dir, "muestra_$stamp.txt").writeText(prompt.trim()) }
        file
    }

    private fun writeWav(file: File, samples: ShortArray, sampleRate: Int) {
        val dataSize = samples.size * 2
        RandomAccessFile(file, "rw").use { out ->
            out.writeBytes("RIFF")
            out.writeInt(Integer.reverseBytes(36 + dataSize))
            out.writeBytes("WAVEfmt ")
            out.writeInt(Integer.reverseBytes(16))
            out.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            out.writeShort(java.lang.Short.reverseBytes(1.toShort()).toInt())
            out.writeInt(Integer.reverseBytes(sampleRate))
            out.writeInt(Integer.reverseBytes(sampleRate * 2))
            out.writeShort(java.lang.Short.reverseBytes(2.toShort()).toInt())
            out.writeShort(java.lang.Short.reverseBytes(16.toShort()).toInt())
            out.writeBytes("data")
            out.writeInt(Integer.reverseBytes(dataSize))
            for (sample in samples) {
                out.writeShort(java.lang.Short.reverseBytes(sample).toInt())
            }
        }
    }

    companion object {
        const val SAMPLE_RATE = 24_000
    }
}

package com.tux.assistant.tools

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.AlarmClock
import java.util.Locale

object DeviceTools {

    fun volume(ctx: Context, action: String): String {
        val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val direction = when (action.lowercase(Locale.ROOT)) {
            "subir", "up" -> AudioManager.ADJUST_RAISE
            "bajar", "down" -> AudioManager.ADJUST_LOWER
            "silenciar", "mute" -> AudioManager.ADJUST_MUTE
            else -> return "Acción de volumen no válida: $action"
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        val level = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return "Volumen $action. Ahora está en $level de $max."
    }

    fun torch(ctx: Context, on: Boolean): String {
        return try {
            val manager = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull { cameraId ->
                val features = manager.getCameraCharacteristics(cameraId)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE)
                features == true
            } ?: return "Este teléfono no tiene linterna."
            manager.setTorchMode(id, on)
            if (on) "Encendí la linterna." else "Apagué la linterna."
        } catch (t: Throwable) {
            "No pude cambiar la linterna: ${t.message}"
        }
    }

    fun setAlarm(ctx: Context, hour: Int, minute: Int, label: String): String {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, h)
            .putExtra(AlarmClock.EXTRA_MINUTES, m)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            "Alarma puesta a las %02d:%02d.".format(h, m)
        } catch (t: Throwable) {
            "No pude poner la alarma: ${t.message}"
        }
    }
}

package com.tux.assistant.launcher

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import java.io.File

/** A snapshot of the phone for the launcher widget. */
data class Stats(
    val battery: Int,
    val charging: Boolean,
    val ramUsedMb: Long,
    val ramTotalMb: Long,
    val load: Float,
    val cores: Int,
) {
    val ramPercent: Int
        get() = if (ramTotalMb <= 0) 0 else ((ramUsedMb * 100) / ramTotalMb).toInt()
}

object SystemStats {

    fun read(ctx: Context): Stats {
        val manager = ctx.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo()
        runCatching { manager?.getMemoryInfo(memory) }
        val total = memory.totalMem / (1024 * 1024)
        val used = (memory.totalMem - memory.availMem) / (1024 * 1024)

        val batteryIntent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        return Stats(
            battery = percent,
            charging = charging,
            ramUsedMb = used,
            ramTotalMb = total,
            load = loadAverage(),
            cores = Runtime.getRuntime().availableProcessors(),
        )
    }

    /** Reading /proc needs no permission and gives the 1 minute load. */
    private fun loadAverage(): Float = try {
        File("/proc/loadavg").readText().trim().split(" ").firstOrNull()?.toFloatOrNull() ?: 0f
    } catch (t: Throwable) {
        0f
    }
}

package org.linuxbooster.mobile

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object RootTools {
    private val lock = Any()
    private fun shell(command: String): String {
        val p = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val output = p.inputStream.bufferedReader().use { it.readText() }
        check(p.waitFor() == 0) { output.ifBlank { "Root недоступен" } }
        return output.trim()
    }
    suspend fun sensors(): String = withContext(Dispatchers.IO) {
        synchronized(lock) {
            shell("id -u").also { check(it == "0") }
            shell("for z in /sys/class/thermal/thermal_zone*; do if [ -r \"$z/temp\" ]; then printf '%s: ' \"$(cat \"$z/type\")\"; cat \"$z/temp\"; fi; done; for c in /sys/devices/system/cpu/cpu[0-9]*/cpufreq/scaling_cur_freq; do if [ -r \"$c\" ]; then printf '%s: ' \"$c\"; cat \"$c\"; fi; done")
        }
    }
    suspend fun change(context: Context, width: Int): String = withContext(Dispatchers.IO) {
        synchronized(lock) {
            require(width in listOf(720, 1080, 1440))
            val current = shell("wm size")
            val physical = Regex("Physical size: (\\d+)x(\\d+)").find(current) ?: error("Размер экрана неизвестен")
            val w = physical.groupValues[1].toInt()
            val h = physical.groupValues[2].toInt()
            require(w == 1440 && h == 2560) { "Пока поддерживается только экран 1440×2560" }
            val prefs = context.getSharedPreferences("display_backup", Context.MODE_PRIVATE)
            if (!prefs.contains("size")) {
                val previous = Regex("Override size: (\\d+x\\d+)").find(current)?.groupValues?.get(1) ?: "reset"
                check(prefs.edit().putString("size", previous).commit()) { "Не удалось сохранить исходное разрешение" }
            }
            shell("wm size ${width}x${width * 16 / 9}")
            shell("wm size")
        }
    }
    suspend fun restore(context: Context): String = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val prefs = context.getSharedPreferences("display_backup", Context.MODE_PRIVATE)
            val previous = prefs.getString("size", null) ?: error("Нет сохранённого разрешения")
            require(previous == "reset" || Regex("\\d+x\\d+").matches(previous))
            shell("wm size $previous")
            val result = shell("wm size")
            check(prefs.edit().remove("size").commit())
            result
        }
    }
}

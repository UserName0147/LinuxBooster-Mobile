package org.linuxbooster.mobile

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Snapshot(val total: Long, val available: Long, val battery: Float?, val charge: Int?)

fun snapshot(context: Context): Snapshot {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val info = ActivityManager.MemoryInfo()
    manager.getMemoryInfo(info)
    val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    return Snapshot(info.totalMem, info.availMem, temp?.takeIf { it != Int.MIN_VALUE }?.div(10f), if (level >= 0 && scale > 0) level * 100 / scale else null)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var data by remember { mutableStateOf(snapshot(this@MainActivity)) }
            val scope = rememberCoroutineScope()
            var rootResult by remember { mutableStateOf("Root не проверен") }
            var busy by remember { mutableStateOf(false) }
            var pending by remember { mutableStateOf<Int?>(null) }
            val context = this@MainActivity
            fun runRoot(action: suspend () -> String) {
                if (busy) return
                busy = true
                scope.launch {
                    try { rootResult = action().ifBlank { "Датчики недоступны" } }
                    catch (e: Exception) { rootResult = e.message ?: "Ошибка Root" }
                    finally { busy = false }
                }
            }
            var dark by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) { while (true) { delay(1000); data = snapshot(this@MainActivity) } }
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Scaffold { padding ->
                    Column(Modifier.padding(padding).padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("LinuxBooster Mobile", style = MaterialTheme.typography.headlineMedium)
                        OutlinedButton(onClick = { dark = !dark }) { Text("Сменить тему") }
                        Text("Мониторинг", style = MaterialTheme.typography.titleLarge)
                        val used = (data.total - data.available).coerceAtLeast(0)
                        val fraction = if (data.total > 0) (used.toDouble() / data.total).toFloat().coerceIn(0f, 1f) else 0f
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Оперативная память")
                                Text("%.2f / %.2f ГиБ".format(used / 1073741824.0, data.total / 1073741824.0))
                                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Аккумулятор")
                                Text(data.charge?.let { "$it%" } ?: "Заряд недоступен")
                                Text(data.battery?.let { "$it °C" } ?: "Температура недоступна")
                            }
                        }
                        Text("Устройство: ${Build.MANUFACTURER} ${Build.MODEL}")
                        Text("Android ${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
                        Text("Логические ядра CPU: ${Runtime.getRuntime().availableProcessors()}")
                        Text("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                        Text("Root · экспериментальные функции", style = MaterialTheme.typography.titleLarge)
                        OutlinedButton(enabled = !busy, onClick = { runRoot { RootTools.sensors() } }) { Text("Прочитать датчики и частоты") }
                        Text("Температуры и частоты выводятся в исходных единицах ядра (обычно м°C и кГц).")
                        Text("Разрешение · только экран 1440×2560. Изменение действует на всю систему.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((width, label) in listOf(720 to "HD", 1080 to "FHD", 1440 to "QHD")) {
                                OutlinedButton(enabled = !busy, onClick = { pending = width }) { Text(label) }
                            }
                        }
                        OutlinedButton(enabled = !busy, onClick = { runRoot { RootTools.restore(context) } }) { Text("Вернуть исходное разрешение") }
                        Text(rootResult)
                        pending?.let { width ->
                            AlertDialog(
                                onDismissRequest = { pending = null },
                                title = { Text("Изменить разрешение?") },
                                text = { Text("Размер: ${width}×${width * 16 / 9}. Настройка сохранится после перезагрузки. Автоматического отката пока нет. При проблемах используйте ADB: adb shell wm size reset.") },
                                confirmButton = { TextButton(onClick = { pending = null; runRoot { RootTools.change(context, width) } }) { Text("Применить") } },
                                dismissButton = { TextButton(onClick = { pending = null }) { Text("Отмена") } }
                            )
                        }
                    }
                }
            }
        }
    }
}

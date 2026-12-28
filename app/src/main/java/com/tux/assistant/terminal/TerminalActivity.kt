package com.tux.assistant.terminal

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tux.assistant.tools.Shell
import com.tux.assistant.ui.TuxTheme
import kotlinx.coroutines.launch

class TerminalActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TuxTheme {
                TerminalScreen(onClose = { finish() })
            }
        }
    }
}

/**
 * A small terminal. It runs commands inside the app, or with root/Shizuku when
 * the phone has them; the bridge with Termux is a pending task.
 */
@Composable
private fun TerminalScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lines = remember { mutableStateListOf<String>() }
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(loadHistory(context)) }

    fun ejecutar(command: String) {
        val clean = command.trim()
        if (clean.isEmpty() || running) return
        lines.add("$ " + clean)
        input = ""
        running = true
        history = (history + clean).distinct().takeLast(60)
        saveHistory(context, history)
        scope.launch {
            val output = runCatching { Shell.run(clean) }.getOrElse { t -> "Error: ${t.message}" }
            lines.add(output.ifBlank { "(sin salida)" })
            running = false
        }
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.size - 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B16))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Volver", tint = Color(0xFF00D9FF))
            }
            Text(
                "Terminal de Tux",
                color = Color(0xFF00D9FF),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                "sin root: solo la app",
                color = Color(0xFF9AA0C3),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (lines.isEmpty()) {
                item {
                    Text(
                        "Escribe un comando y pulsa Intro. Sin root o Shizuku solo ves los archivos de la app.\n" +
                            "Prueba: ls, uname -a, df -h, getprop ro.product.model",
                        color = Color(0xFF9AA0C3),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                }
            }
            items(lines) { line ->
                Text(
                    text = line,
                    color = if (line.startsWith("$ ")) Color(0xFFFF00FF) else Color(0xFFE8F3EE),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }
            if (running) {
                item {
                    Text("…", color = Color(0xFF00D9FF), fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ls", "uname -a", "df -h", "getprop ro.product.model").forEach { quick ->
                Text(
                    quick,
                    color = Color(0xFF00D9FF),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .background(Color(0xFF1A1A2E), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text("comando", color = Color(0xFF9AA0C3), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                },
                textStyle = androidx.compose.ui.text.TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = Color(0xFFE8F3EE),
                ),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { ejecutar(input) }),
            )
            IconButton(
                onClick = { ejecutar(input) },
                modifier = Modifier.background(Color(0xFF00D9FF), RoundedCornerShape(10.dp)),
            ) {
                if (running) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(4.dp),
                        strokeWidth = 2.dp,
                        color = Color(0xFF0B0B16),
                    )
                } else {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Ejecutar", tint = Color(0xFF0B0B16))
                }
            }
        }
    }
}

private fun historyPrefs(context: Context) =
    context.getSharedPreferences("tux_terminal", Context.MODE_PRIVATE)

private fun loadHistory(context: Context): List<String> =
    historyPrefs(context).getString("historial", "").orEmpty()
        .split("\n")
        .filter { it.isNotBlank() }

private fun saveHistory(context: Context, history: List<String>) {
    historyPrefs(context).edit().putString("historial", history.joinToString("\n")).apply()
}

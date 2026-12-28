package com.tux.assistant.lock

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tux.assistant.MainActivity
import com.tux.assistant.terminal.TerminalActivity
import com.tux.assistant.ui.TuxFace
import com.tux.assistant.ui.TuxTheme
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The lock screen of Tux. It is a view over the system lock screen, so the PIN
 * of Android still works: Tux only shows the clock, its face and two shortcuts.
 */
class LockActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            TuxTheme {
                CandadoScreen(onClose = { finish() })
            }
        }
    }

    @Deprecated("El botón atrás no cierra el candado de Tux.")
    override fun onBackPressed() = Unit
}

@Composable
private fun CandadoScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var ahora by remember { mutableStateOf(LocalDateTime.now()) }
    var bateria by remember { mutableStateOf(leerBateria(ctx)) }
    var arrastre by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            ahora = LocalDateTime.now()
            bateria = leerBateria(ctx)
            delay(1000)
        }
    }

    LaunchedEffect(arrastre) {
        if (arrastre < -200f) onClose()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101024))
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, delta ->
                    arrastre = (arrastre + delta).coerceIn(-520f, 0f)
                }
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(0, arrastre.roundToInt()) }
                .padding(horizontal = 28.dp, vertical = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    ahora.format(DateTimeFormatter.ofPattern("HH:mm")),
                    color = Color(0xFF00D9FF),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 78.sp,
                )
                Text(
                    ahora.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("es-ES")))
                        .replaceFirstChar { it.uppercase() },
                    color = Color(0xFF9AA0C3),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                )
                Text(
                    "${bateria.first}%${if (bateria.second) " ⚡" else ""}",
                    color = Color(0xFFFF00FF),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.size(104.dp)) {
                    TuxFace(modifier = Modifier.fillMaxSize())
                }
                Text(
                    "Desliza hacia arriba para abrir",
                    color = Color(0xFF9AA0C3),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Atajo("Tux") { abrir(ctx, MainActivity::class.java) }
                Atajo("Terminal") { abrir(ctx, TerminalActivity::class.java) }
            }
        }
    }
}

@Composable
private fun Atajo(texto: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.background(Color(0xFF23233F), RoundedCornerShape(14.dp)),
    ) {
        Text(texto, color = Color(0xFF00D9FF), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    }
}

private fun abrir(ctx: Context, target: Class<*>) {
    runCatching {
        ctx.startActivity(
            Intent(ctx, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun leerBateria(ctx: Context): Pair<Int, Boolean> {
    val manager = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    return manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) to manager.isCharging
}

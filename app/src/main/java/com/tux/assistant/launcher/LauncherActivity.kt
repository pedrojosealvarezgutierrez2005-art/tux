package com.tux.assistant.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tux.assistant.MainActivity
import com.tux.assistant.browser.BrowserActivity
import com.tux.assistant.terminal.TerminalActivity
import com.tux.assistant.ui.TuxFace
import com.tux.assistant.ui.TuxTheme
import com.tux.assistant.updates.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Fondo = Color(0xFF1A1A2E)
private val Panel = Color(0xFF23233F)
private val Cian = Color(0xFF00D9FF)
private val Magenta = Color(0xFFFF00FF)
private val Texto = Color(0xFFE8E8FF)
private val Apagado = Color(0xFF9AA0C3)

/** The HOME screen of the phone: clock, phone state, apps and the dock. */
class LauncherActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TuxTheme {
                LauncherScreen()
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun LauncherScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var apps by remember { mutableStateOf(emptyList<LauncherApp>()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Todas") }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var stats by remember { mutableStateOf(SystemStats.read(ctx)) }
    var mood by remember { mutableStateOf(TuxMood.estado(ctx)) }

    var release by remember { mutableStateOf<Updater.Release?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var downloading by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { AppCatalog.load(ctx) }
        loading = false
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            stats = SystemStats.read(ctx)
            mood = TuxMood.estado(ctx)
            delay(1000)
        }
    }

    LaunchedEffect(Unit) {
        val found = Updater.latest()
        if (found != null && Updater.esNueva(found.tag)) release = found
    }

    val categories = remember(apps) {
        listOf("Todas") + listOf("Social", "Trabajo", "Juegos", "Multimedia", "Sistema", AppCatalog.OTRAS)
            .filter { name -> apps.any { it.category == name } }
    }

    val visible = remember(apps, query, category) {
        val needle = query.trim().lowercase(Locale.getDefault())
        apps.filter { app ->
            (category == "Todas" || app.category == category) &&
                (needle.isEmpty() || app.label.lowercase(Locale.getDefault()).contains(needle) ||
                    app.packageName.lowercase(Locale.getDefault()).contains(needle))
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Fondo).systemBarsPadding()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Header(
                    now = now,
                    stats = stats,
                    mood = mood,
                    release = release,
                    onUpdate = { showUpdate = true },
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Buscar apps", color = Apagado, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        categories.forEach { name ->
                            val active = name == category
                            Text(
                                name,
                                color = if (active) Fondo else Cian,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .background(if (active) Cian else Panel, RoundedCornerShape(10.dp))
                                    .clickable { category = name }
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }

            items(visible, key = { it.packageName + "/" + it.activityName }) { app ->
                AppTile(app)
            }

            if (loading || visible.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        if (loading) "Leyendo las apps del teléfono…" else "Ninguna app coincide.",
                        color = Apagado,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 18.dp),
                    )
                }
            }
        }

        HorizontalDivider(color = Panel)

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            DockItem("Tux", Icons.Outlined.ChatBubbleOutline) { ctx.open(MainActivity::class.java) }
            DockItem("Terminal", Icons.Outlined.Terminal) { ctx.open(TerminalActivity::class.java) }
            DockItem("Navegador", Icons.Outlined.Public) { ctx.open(BrowserActivity::class.java) }
            DockItem("Sistema", Icons.Outlined.Settings) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
    }

    if (showUpdate) {
        val update = release ?: return
        AlertDialog(
            onDismissRequest = { if (!downloading) showUpdate = false },
            containerColor = Fondo,
            title = { Text("Tux ${update.tag}", color = Cian, fontFamily = FontFamily.Monospace) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        update.notes.ifBlank { "Hay una versión nueva de Tux." }.take(600),
                        color = Texto,
                        fontSize = 12.sp,
                    )
                    updateError?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp) }
                    if (downloading) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth(),
                            color = Cian,
                        )
                        Text("${(progress * 100).toInt()}%", color = Apagado, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = update.apkUrl != null && !downloading,
                    onClick = {
                        val url = update.apkUrl ?: return@TextButton
                        updateError = null
                        downloading = true
                        scope.launch {
                            runCatching {
                                val file = Updater.descargar(ctx, url) { percent -> progress = percent / 100f }
                                Updater.instalar(ctx, file)
                            }.onFailure { t ->
                                updateError = "No pude descargar: ${t.message ?: "error"}. Abre la página de la versión."
                            }
                            downloading = false
                        }
                    },
                ) { Text(if (downloading) "Descargando…" else "Descargar e instalar", color = Cian) }
            },
            dismissButton = {
                TextButton(onClick = { Updater.abrirPagina(ctx); showUpdate = false }) {
                    Text("Ver en GitHub", color = Apagado)
                }
            },
        )
    }
}

@Composable
private fun Header(
    now: LocalDateTime,
    stats: Stats,
    mood: TuxMood.Estado,
    release: Updater.Release?,
    onUpdate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    now.format(DateTimeFormatter.ofPattern("HH:mm")),
                    color = Cian,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 58.sp,
                )
                Text(
                    now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("es-ES")))
                        .replaceFirstChar { it.uppercase() },
                    color = Apagado,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp)) {
                Box(modifier = Modifier.size(58.dp)) {
                    TuxFace(modifier = Modifier.fillMaxSize())
                }
                Text(mood.texto, color = Magenta, fontSize = 9.sp, textAlign = TextAlign.Center)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Stat("RAM", "${stats.ramUsedMb}/${stats.ramTotalMb} MB")
            Stat("CPU", "${"%.2f".format(stats.load)} · ${stats.cores} núcleos")
            Stat("BAT", "${stats.battery}%${if (stats.charging) " ⚡" else ""}")
        }

        if (release != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Magenta.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                    .clickable(onClick = onUpdate)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Actualización ${release.tag} disponible", color = Magenta, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("Instalar", color = Cian, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Stat(name: String, value: String) {
    Column {
        Text(name, color = Apagado, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
        Text(value, color = Texto, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(app: LauncherApp) {
    val ctx = LocalContext.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .background(Panel, RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = { AppCatalog.open(ctx, app) },
                onLongClick = { AppCatalog.info(ctx, app.packageName) },
            )
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        androidx.compose.foundation.Image(
            bitmap = app.icon,
            contentDescription = app.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(42.dp),
        )
        Text(
            app.label,
            color = Texto,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 5.dp),
        )
    }
}

@Composable
private fun DockItem(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(76.dp)
            .background(Panel, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
    ) {
        Icon(icon, contentDescription = label, tint = Cian, modifier = Modifier.size(22.dp))
        Text(label, color = Apagado, fontFamily = FontFamily.Monospace, fontSize = 9.sp)
    }
}

private fun Context.open(target: Class<*>) {
    runCatching { startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

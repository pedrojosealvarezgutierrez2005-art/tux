package com.tux.assistant.launcher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
    var category by remember { mutableStateOf("") }
    var ajustes by remember { mutableStateOf(LauncherPrefs.ajustes(ctx)) }
    var propias by remember { mutableStateOf(LauncherPrefs.categorias(ctx)) }
    var fijados by remember { mutableStateOf(LauncherPrefs.fijados(ctx)) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var stats by remember { mutableStateOf(SystemStats.read(ctx)) }
    var mood by remember { mutableStateOf(TuxMood.estado(ctx)) }
    var revision by remember { mutableStateOf(0) }

    var showSettings by remember { mutableStateOf(false) }
    var menuApp by remember { mutableStateOf<LauncherApp?>(null) }
    var moverApp by remember { mutableStateOf<LauncherApp?>(null) }
    var nuevaCategoria by remember { mutableStateOf<String?>(null) }

    var esInicio by remember { mutableStateOf(PantallaInicio.esTux(ctx)) }
    val ciclo = LocalLifecycleOwner.current
    val pedirInicio = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        esInicio = PantallaInicio.esTux(ctx)
        if (!esInicio) PantallaInicio.abrirAjustes(ctx)
    }

    var release by remember { mutableStateOf<Updater.Release?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var downloading by remember { mutableStateOf(false) }
    var updateError by remember { mutableStateOf<String?>(null) }

    fun recargar() {
        propias = LauncherPrefs.categorias(ctx)
        fijados = LauncherPrefs.fijados(ctx)
        ajustes = LauncherPrefs.ajustes(ctx)
        revision++
    }

    // Coming back from the settings or from a new install: refresh apps and the home state.
    DisposableEffect(ciclo) {
        val observador = LifecycleEventObserver { _, evento ->
            if (evento != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            esInicio = PantallaInicio.esTux(ctx)
            recargar()
            scope.launch {
                val lista = withContext(Dispatchers.IO) { AppCatalog.load(ctx) }
                if (lista.size != apps.size) apps = lista
            }
        }
        ciclo.lifecycle.addObserver(observador)
        onDispose { ciclo.lifecycle.removeObserver(observador) }
    }

    // While Tux is not the home app, look again every few seconds: the notice goes away by itself.
    LaunchedEffect(esInicio) {
        while (!esInicio) {
            delay(4000)
            if (PantallaInicio.esTux(ctx)) {
                esInicio = true
                break
            }
        }
    }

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

    val automaticas = remember(apps) {
        listOf("Social", "Trabajo", "Juegos", "Multimedia", "Sistema", AppCatalog.OTRAS)
            .filter { name -> apps.any { it.category == name } }
    }
    val categorias = remember(automaticas, propias) { automaticas + propias }

    val visibles = remember(apps, query, category, revision) {
        val aguja = query.trim().lowercase(Locale.getDefault())
        apps.filter { app ->
            val suya = LauncherPrefs.categoriaDe(ctx, app)
            (category.isEmpty() || suya == category) &&
                (aguja.isEmpty() || app.label.lowercase(Locale.getDefault()).contains(aguja) ||
                    app.packageName.lowercase(Locale.getDefault()).contains(aguja))
        }
    }

    val enInicio = remember(apps, fijados) {
        fijados.mapNotNull { clave -> apps.firstOrNull { LauncherPrefs.clave(it) == clave } }
    }

    Column(modifier = Modifier.fillMaxSize().background(Fondo).systemBarsPadding()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(ajustes.columnas),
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
                    ajustes = ajustes,
                    release = release,
                    onSettings = { showSettings = true },
                    onUpdate = { showUpdate = true },
                )
            }

            if (!esInicio) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Magenta.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                            .clickable {
                                val intent = PantallaInicio.intentRol(ctx)
                                if (intent != null) {
                                    runCatching { pedirInicio.launch(intent) }
                                        .onFailure { PantallaInicio.abrirAjustes(ctx) }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Tux no es tu pantalla de inicio",
                            color = Magenta,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text("Poner", color = Cian, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (ajustes.fijados && enInicio.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("En la pantalla de inicio", color = Apagado, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            enInicio.forEach { app ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(62.dp)
                                        .combinedClickable(
                                            onClick = { AppCatalog.open(ctx, app) },
                                            onLongClick = { menuApp = app },
                                        ),
                                ) {
                                    androidx.compose.foundation.Image(
                                        bitmap = app.icon,
                                        contentDescription = app.label,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(38.dp),
                                    )
                                    if (ajustes.etiquetas) {
                                        Text(
                                            app.label,
                                            color = Texto,
                                            fontSize = 9.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (ajustes.buscar) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Buscar apps", color = Apagado, fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                visibles.firstOrNull()?.let { AppCatalog.open(ctx, it) }
                            }),
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Borrar la búsqueda", tint = Apagado)
                                    }
                                }
                            },
                        )
                        if (ajustes.categorias) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                categorias.forEach { name ->
                                    Chip(name, name == category) { category = if (category == name) "" else name }
                                }
                                Chip("+", false) { nuevaCategoria = "" }
                            }
                        }
                    }
                }
            }

            items(visibles, key = { LauncherPrefs.clave(it) }) { app ->
                AppTile(
                    app = app,
                    mostrarEtiqueta = ajustes.etiquetas,
                    onClick = { AppCatalog.open(ctx, app) },
                    onLongClick = { menuApp = app },
                )
            }

            if (loading || visibles.isEmpty()) {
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

    menuApp?.let { app ->
        AlertDialog(
            onDismissRequest = { menuApp = null },
            containerColor = Fondo,
            title = { Text(app.label, color = Cian, fontFamily = FontFamily.Monospace) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = { AppCatalog.open(ctx, app); menuApp = null }) { Text("Abrir", color = Texto) }
                    TextButton(onClick = { moverApp = app; menuApp = null }) { Text("Mover a una categoría…", color = Texto) }
                    TextButton(onClick = {
                        LauncherPrefs.alternarFijado(ctx, app)
                        recargar()
                        menuApp = null
                    }) {
                        Text(
                            if (LauncherPrefs.estaFijado(ctx, app)) "Quitar de la pantalla de inicio" else "Poner en la pantalla de inicio",
                            color = Texto,
                        )
                    }
                    TextButton(onClick = { AppCatalog.info(ctx, app.packageName); menuApp = null }) {
                        Text("Información de la app", color = Texto)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { menuApp = null }) { Text("Cerrar", color = Apagado) } },
        )
    }

    moverApp?.let { app ->
        val actual = LauncherPrefs.categoriaManual(ctx, app.packageName)
        AlertDialog(
            onDismissRequest = { moverApp = null },
            containerColor = Fondo,
            title = { Text("Categoría de ${app.label}", color = Cian, fontFamily = FontFamily.Monospace, fontSize = 15.sp) },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TextButton(onClick = {
                        LauncherPrefs.mover(ctx, app.packageName, null)
                        recargar()
                        moverApp = null
                    }) { Text("Automática (${app.category})", color = if (actual == null) Cian else Texto) }
                    categorias.forEach { name ->
                        TextButton(onClick = {
                            LauncherPrefs.mover(ctx, app.packageName, name)
                            recargar()
                            moverApp = null
                        }) { Text(name, color = if (actual == name) Cian else Texto) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moverApp = null }) { Text("Cerrar", color = Apagado) } },
        )
    }

    nuevaCategoria?.let { inicial ->
        var texto by remember(inicial) { mutableStateOf(inicial) }
        AlertDialog(
            onDismissRequest = { nuevaCategoria = null },
            containerColor = Fondo,
            title = { Text("Nueva categoría", color = Cian, fontFamily = FontFamily.Monospace, fontSize = 16.sp) },
            text = {
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it },
                    label = { Text("Nombre", color = Apagado) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (LauncherPrefs.agregarCategoria(ctx, texto)) {
                        recargar()
                        nuevaCategoria = null
                    }
                }) { Text("Crear", color = Cian) }
            },
            dismissButton = { TextButton(onClick = { nuevaCategoria = null }) { Text("Cancelar", color = Apagado) } },
        )
    }

    if (showSettings) {
        LauncherSettingsDialog(
            ctx = ctx,
            ajustes = ajustes,
            propias = propias,
            onAjustes = {
                LauncherPrefs.guardarAjustes(ctx, it)
                ajustes = it
            },
            onCambioCategorias = { recargar() },
            onPredeterminar = {
                val intent = PantallaInicio.intentRol(ctx)
                if (intent != null) {
                    runCatching { pedirInicio.launch(intent) }.onFailure { PantallaInicio.abrirAjustes(ctx) }
                }
            },
            onCerrar = { showSettings = false },
        )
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
private fun Chip(texto: String, activa: Boolean, onClick: () -> Unit) {
    Text(
        texto,
        color = if (activa) Fondo else Cian,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        modifier = Modifier
            .background(if (activa) Cian else Panel, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
    )
}

@Composable
private fun Header(
    now: LocalDateTime,
    stats: Stats,
    mood: TuxMood.Estado,
    ajustes: LauncherPrefs.Ajustes,
    release: Updater.Release?,
    onSettings: () -> Unit,
    onUpdate: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                if (ajustes.reloj) {
                    Text(
                        now.format(DateTimeFormatter.ofPattern("HH:mm")),
                        color = Cian,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 58.sp,
                    )
                }
                Text(
                    now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.forLanguageTag("es-ES")))
                        .replaceFirstChar { it.uppercase() },
                    color = Apagado,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp)) {
                Box(modifier = Modifier.size(54.dp)) {
                    TuxFace(modifier = Modifier.fillMaxSize())
                }
                Text(mood.texto, color = Magenta, fontSize = 9.sp, textAlign = TextAlign.Center)
            }
            IconButton(onClick = onSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = "Ajustes del launcher", tint = Apagado)
            }
        }

        if (ajustes.stats) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Stat("RAM", "${stats.ramUsedMb}/${stats.ramTotalMb} MB")
                Stat("CPU", "%.2f".format(stats.load) + " · " + stats.cores + " núcleos")
                Stat("BAT", "${stats.battery}%${if (stats.charging) " ⚡" else ""}")
            }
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
private fun AppTile(
    app: LauncherApp,
    mostrarEtiqueta: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .background(Panel, RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
    ) {
        androidx.compose.foundation.Image(
            bitmap = app.icon,
            contentDescription = app.label,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(42.dp),
        )
        if (mostrarEtiqueta) {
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

@Composable
private fun LauncherSettingsDialog(
    ctx: Context,
    ajustes: LauncherPrefs.Ajustes,
    propias: List<String>,
    onAjustes: (LauncherPrefs.Ajustes) -> Unit,
    onCambioCategorias: () -> Unit,
    onPredeterminar: () -> Unit,
    onCerrar: () -> Unit,
) {
    var nueva by remember { mutableStateOf("") }
    var renombrar by remember { mutableStateOf<String?>(null) }
    var textoRenombrar by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = Fondo,
        title = { Text("Ajustes del launcher", color = Cian, fontFamily = FontFamily.Monospace, fontSize = 17.sp) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Columnas de apps: ${ajustes.columnas}", color = Texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onAjustes(ajustes.copy(columnas = (ajustes.columnas - 1).coerceAtLeast(3))) }) {
                        Text("−", color = Cian)
                    }
                    TextButton(onClick = { onAjustes(ajustes.copy(columnas = (ajustes.columnas + 1).coerceAtMost(6))) }) {
                        Text("+", color = Cian)
                    }
                }

                Opcion("Reloj", ajustes.reloj) { onAjustes(ajustes.copy(reloj = it)) }
                Opcion("Buscar apps", ajustes.buscar) { onAjustes(ajustes.copy(buscar = it)) }
                Opcion("Datos del teléfono", ajustes.stats) { onAjustes(ajustes.copy(stats = it)) }
                Opcion("Botones de categorías", ajustes.categorias) { onAjustes(ajustes.copy(categorias = it)) }
                Opcion("Nombres bajo los iconos", ajustes.etiquetas) { onAjustes(ajustes.copy(etiquetas = it)) }
                Opcion("Apps fijadas arriba", ajustes.fijados) { onAjustes(ajustes.copy(fijados = it)) }

                HorizontalDivider(color = Panel)
                TextButton(onClick = onPredeterminar) {
                    Text("Hacer que Tux sea la pantalla de inicio", color = Cian, fontSize = 12.sp)
                }
                Text(
                    "Si el teléfono vuelve a su launcher, revisa Ajustes → Apps → Apps predeterminadas → " +
                        "Inicio. En MIUI, apaga la optimización de batería para Tux.",
                    color = Apagado,
                    fontSize = 11.sp,
                )

                HorizontalDivider(color = Panel)
                Text("Tus categorías", color = Texto, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Mantén pulsada una app y elige «Mover a una categoría» para cambiarla. " +
                        "Las apps sin cambio siguen su categoría automática.",
                    color = Apagado,
                    fontSize = 11.sp,
                )
                propias.forEach { name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, color = Texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { renombrar = name; textoRenombrar = name }) {
                            Text("Renombrar", color = Cian, fontSize = 12.sp)
                        }
                        TextButton(onClick = {
                            LauncherPrefs.borrarCategoria(ctx, name)
                            onCambioCategorias()
                        }) { Text("Borrar", color = Color(0xFFFF8A80), fontSize = 12.sp) }
                    }
                }
                if (propias.isEmpty()) Text("Todavía no hay categorías propias.", color = Apagado, fontSize = 11.sp)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = nueva,
                        onValueChange = { nueva = it },
                        label = { Text("Nueva categoría", color = Apagado, fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        if (LauncherPrefs.agregarCategoria(ctx, nueva)) {
                            nueva = ""
                            onCambioCategorias()
                        }
                    }) { Text("Añadir", color = Cian) }
                }

                Text(
                    "Para poner una app en la pantalla de inicio, mantén pulsada la app y elige " +
                        "«Poner en la pantalla de inicio».",
                    color = Apagado,
                    fontSize = 11.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = onCerrar) { Text("Cerrar", color = Cian) } },
    )

    renombrar?.let { viejo ->
        AlertDialog(
            onDismissRequest = { renombrar = null },
            containerColor = Fondo,
            title = { Text("Renombrar categoría", color = Cian, fontSize = 15.sp) },
            text = {
                OutlinedTextField(
                    value = textoRenombrar,
                    onValueChange = { textoRenombrar = it },
                    singleLine = true,
                    label = { Text("Nombre", color = Apagado) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (LauncherPrefs.renombrarCategoria(ctx, viejo, textoRenombrar)) {
                        renombrar = null
                        onCambioCategorias()
                    }
                }) { Text("Guardar", color = Cian) }
            },
            dismissButton = { TextButton(onClick = { renombrar = null }) { Text("Cancelar", color = Apagado) } },
        )
    }
}

@Composable
private fun Opcion(texto: String, activo: Boolean, onCambio: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(texto, color = Texto, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = activo, onCheckedChange = onCambio)
    }
}

private fun Context.open(target: Class<*>) {
    runCatching { startActivity(Intent(this, target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

package com.tux.assistant.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tux.assistant.BuildConfig
import com.tux.assistant.Msg
import com.tux.assistant.TuxViewModel
import com.tux.assistant.core.BrainState
import com.tux.assistant.core.ModelStore
import com.tux.assistant.core.Registro
import com.tux.assistant.lock.Guardia
import com.tux.assistant.updates.Updater
import com.tux.assistant.server.ServerService
import com.tux.assistant.server.TuxServer
import com.tux.assistant.tools.AccessibilityBridge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuxScreen(vm: TuxViewModel = viewModel()) {
    val context = LocalContext.current
    val brainState by vm.brain.state.collectAsState()
    val speaking by vm.speaker.speaking.collectAsState()
    val listening by vm.listener.listening.collectAsState()
    val partial by vm.listener.partial.collectAsState()
    val serverRunning by vm.server.running.collectAsState()

    var input by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.listen() else vm.showError("Necesito el permiso del micrófono para escucharte.")
    }

    fun onMic() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) vm.listen() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(vm.messages.size, vm.streaming) {
        val total = vm.messages.size + if (vm.streaming.isNotBlank()) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(TuxBackground)
            .systemBarsPadding(),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(220.dp)) {
            TuxFace(
                modifier = Modifier.fillMaxSize().padding(6.dp),
                speaking = speaking,
                listening = listening,
                thinking = vm.busy,
            )
            Row(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { vm.newChat() }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Nueva charla", tint = TuxMuted)
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Outlined.Settings, contentDescription = "Ajustes", tint = TuxMuted)
                }
            }
            Text(
                text = statusLine(brainState, listening, speaking, vm.busy),
                color = if (brainState is BrainState.Failed) Color(0xFFFF8A80) else TuxMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            )
        }

        HorizontalDivider(color = Color(0xFF16232A))

        if (brainState is BrainState.Idle || brainState is BrainState.Failed) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (ModelStore.actual(context) == null) "Elige un modelo GGUF en Ajustes."
                    else "El modelo está descargado, pero no cargado.",
                    color = TuxMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                if (ModelStore.actual(context) != null) {
                    Button(onClick = { vm.loadModel() }) { Text("Cargar modelo") }
                }
                OutlinedButton(onClick = { showSettings = true }) { Text("Ajustes") }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (vm.messages.isEmpty() && vm.streaming.isBlank()) {
                item {
                    Text(
                        text = "Soy Tux. Puedo buscar en internet, abrir apps, leer la pantalla y pulsar por ti. " +
                            "Habla o escribe lo que quieres.",
                        color = TuxMuted,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            items(vm.messages) { message -> MessageBubble(message) }
            if (vm.streaming.isNotBlank()) {
                item { MessageBubble(Msg(fromUser = false, text = vm.streaming), streaming = true) }
            }
        }

        vm.error?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(message, color = Color(0xFFFF8A80), fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.error = null }) { Text("Cerrar", color = TuxMuted) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = if (listening && partial.isNotBlank()) partial else input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (listening) "Escuchando…" else "Escribe o dicta…", color = TuxMuted) },
                shape = RoundedCornerShape(16.dp),
                maxLines = 4,
            )
            IconButton(
                onClick = { onMic() },
                modifier = Modifier.background(if (listening) TuxAmber else TuxSurface, RoundedCornerShape(14.dp)),
            ) {
                Icon(Icons.Outlined.Mic, contentDescription = "Hablar", tint = if (listening) TuxBackground else TuxMint)
            }
            IconButton(
                onClick = {
                    if (vm.busy) return@IconButton
                    vm.send(input)
                    input = ""
                },
                modifier = Modifier.background(TuxMint, RoundedCornerShape(14.dp)),
            ) {
                if (vm.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = TuxBackground)
                } else {
                    Icon(Icons.Outlined.Send, contentDescription = "Enviar", tint = TuxBackground)
                }
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = { showSettings = false },
            containerColor = TuxBackground,
        ) {
            SettingsContent(vm = vm, serverRunning = serverRunning, onClose = { showSettings = false })
        }
    }
}

@Composable
private fun MessageBubble(message: Msg, streaming: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .background(
                    color = if (message.fromUser) Color(0xFF123F36) else TuxSurface,
                    shape = RoundedCornerShape(16.dp),
                )
                .padding(12.dp),
        ) {
            Text(
                text = if (message.text.isBlank()) "…" else message.text,
                color = TuxText,
                fontSize = 15.sp,
            )
        }
    }
}

private fun statusLine(state: BrainState, listening: Boolean, speaking: Boolean, busy: Boolean): String =
    when {
        listening -> "te escucho"
        speaking -> "hablando"
        busy -> "pensando"
        state is BrainState.Ready -> "modelo local listo"
        state is BrainState.Loading -> state.message
        state is BrainState.Failed -> "modelo no cargado"
        else -> "iniciando"
    }

@Composable
private fun SettingsContent(vm: TuxViewModel, serverRunning: Boolean, onClose: () -> Unit) {
    val context = LocalContext.current
    var codigo by remember { mutableStateOf<String?>(null) }
    var seconds by remember { mutableStateOf(0L) }
    var refresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val devices = remember(refresh) { vm.pairing.devices() }
    val samples = remember(refresh, vm.voiceRevision) { vm.voiceProfile.samples() }
    val grabadas = remember(refresh, vm.voiceRevision) { vm.voiceProfile.recordedPrompts() }
    val brainState by vm.brain.state.collectAsState()
    val ip = remember { TuxServer.localIp() ?: "sin red" }
    val publica by vm.server.publica.collectAsState()
    val abriendoInternet by vm.server.abriendoInternet.collectAsState()
    val errorInternet by vm.server.errorInternet.collectAsState()
    val autoInternet by vm.server.auto.collectAsState()

    LaunchedEffect(codigo) {
        while (codigo != null) {
            seconds = vm.pairing.secondsLeft()
            if (seconds <= 0) {
                codigo = null
                break
            }
            delay(1000)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 640.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ajustes de Tux", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TuxText)

        Section("Modelo local") {
            var falloModelo by remember { mutableStateOf<String?>(null) }
            var copiando by remember { mutableStateOf(false) }
            val modelo = remember(refresh, brainState) { ModelStore.actual(context) }
            val elegir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    copiando = true
                    falloModelo = null
                    vm.importarModelo(uri, nombreDe(context, uri)) { fallo ->
                        falloModelo = fallo
                        copiando = false
                        refresh++
                    }
                }
            }

            Text(
                text = when (val state = brainState) {
                    is BrainState.Ready -> "El modelo está cargado en la CPU."
                    is BrainState.Loading -> state.message
                    is BrainState.Failed -> state.message
                    BrainState.Idle -> "Sin cargar."
                },
                color = TuxMuted,
                fontSize = 13.sp,
            )
            if (modelo != null) {
                Text(ModelStore.describe(modelo), color = TuxMint, fontSize = 12.sp)
            } else {
                Text(
                    "El APK trae el motor, no la IA. Descarga un modelo GGUF en tu teléfono y elígelo aquí.",
                    color = TuxMuted,
                    fontSize = 12.sp,
                )
            }
            vm.modelos.forEach { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (ModelStore.esElegido(context, file)) "● " else "○ ") + ModelStore.describe(file),
                        color = if (ModelStore.esElegido(context, file)) TuxMint else TuxMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { vm.usarModelo(file) }) { Text("Usar", color = TuxMint, fontSize = 12.sp) }
                    TextButton(onClick = { vm.borrarModelo(file) }) { Text("Borrar", color = Color(0xFFFF8A80), fontSize = 12.sp) }
                }
            }
            falloModelo?.let { Text(it, color = Color(0xFFFF8A80), fontSize = 12.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { elegir.launch(arrayOf("*/*")) }, enabled = !copiando) {
                    Text(if (copiando) "Copiando…" else "Elegir archivo GGUF")
                }
                if (modelo != null && brainState !is BrainState.Ready) {
                    OutlinedButton(onClick = { vm.recargarModelo() }) { Text("Cargar modelo") }
                }
            }
            Text(
                "Tux copia el archivo a su almacenamiento y no toca el original. Después funciona sin internet.",
                color = TuxMuted,
                fontSize = 11.sp,
            )
        }

        Section("Actualizaciones") {
            var bajando by remember { mutableStateOf(false) }
            var aviso by remember { mutableStateOf<String?>(null) }
            Text("Versión instalada: ${BuildConfig.VERSION_NAME}", color = TuxMuted, fontSize = 13.sp)
            OutlinedButton(
                enabled = !bajando,
                onClick = {
                    aviso = null
                    bajando = true
                    scope.launch {
                        val anterior = Updater.anterior()
                        val url = anterior?.apkUrl
                        if (url == null) {
                            aviso = "No encontré una versión anterior publicada."
                        } else {
                            runCatching {
                                val archivo = Updater.descargar(context, url) { }
                                Updater.instalar(context, archivo)
                            }.onFailure { t ->
                                aviso = "No pude descargar: ${t.message ?: "error"}. Abre la página de la versión."
                            }
                        }
                        bajando = false
                    }
                },
            ) { Text(if (bajando) "Buscando…" else "Volver a la versión anterior") }
            aviso?.let { Text(it, color = TuxMuted, fontSize = 12.sp) }
            Text(
                "Si una versión nueva falla en el teléfono, vuelve a la anterior desde aquí.",
                color = TuxMuted,
                fontSize = 11.sp,
            )
        }

        Section("Servidor en este teléfono") {
            Text(
                "El servidor corre dentro de este teléfono. No hay servidor externo y no se paga nada. " +
                    "Otro dispositivo abre http://$ip:8765 en tu misma red o en tu punto de acceso.",
                color = TuxMuted,
                fontSize = 13.sp,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = serverRunning,
                    onCheckedChange = { on ->
                        val intent = Intent(context, ServerService::class.java)
                        if (!on) context.stopService(intent)
                        else ContextCompat.startForegroundService(context, intent)
                    },
                )
                Text(if (serverRunning) "  En línea" else "  Apagado", color = TuxText, fontSize = 14.sp)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = autoInternet,
                    onCheckedChange = { vm.server.setAuto(it) },
                    enabled = serverRunning,
                )
                Text("  Abrir al internet cuando haya", color = TuxText, fontSize = 14.sp)
            }
            Text(
                "Con Wi-Fi e internet, Tux pide al router abrir el puerto 8765. Sin internet, o en datos " +
                    "móviles, sigue solo en tu red local.",
                color = TuxMuted,
                fontSize = 12.sp,
            )

            val url = publica
            if (url != null) {
                Text("Dirección pública: $url", color = TuxMint, fontSize = 14.sp)
                Text(
                    "Cualquier red puede abrirla, pero solo un dispositivo con token vinculado puede usar Tux. " +
                        "El enlace usa HTTP: compártelo solo con quien confíes.",
                    color = TuxMuted,
                    fontSize = 12.sp,
                )
                if (!autoInternet) {
                    TextButton(onClick = { vm.server.cerrarInternet() }) { Text("Cerrar el acceso a internet") }
                }
            } else {
                Text(
                    if (abriendoInternet) "Buscando el router…" else "Solo red local: http://$ip:8765",
                    color = TuxMuted,
                    fontSize = 13.sp,
                )
                if (!autoInternet) {
                    Button(
                        onClick = { vm.server.abrirInternet() },
                        enabled = serverRunning && !abriendoInternet,
                    ) { Text(if (abriendoInternet) "Abriendo…" else "Abrir al internet") }
                }
                errorInternet?.let { error ->
                    Text(error, color = TuxMuted, fontSize = 12.sp)
                }
            }
        }

        Section("Vinculación de dispositivos") {
            Text(
                "Solo un dispositivo con código puede usar tu Tux. El código dura dos minutos.",
                color = TuxMuted,
                fontSize = 13.sp,
            )
            codigo?.let { code ->
                Text(code, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = TuxMint)
                Text("Vence en $seconds s", color = TuxMuted, fontSize = 12.sp)
            } ?: Button(onClick = {
                codigo = vm.pairing.newCode()
                refresh++
            }) { Text("Generar código") }

            devices.forEach { device ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(device.name, color = TuxText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        vm.pairing.revoke(device.token)
                        refresh++
                    }) { Text("Quitar", color = Color(0xFFFF8A80)) }
                }
            }
            if (devices.isEmpty()) Text("Ningún dispositivo vinculado.", color = TuxMuted, fontSize = 12.sp)
        }

        Section("Manos libres") {
            val permisoManos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) vm.activarManosLibres(true)
                else vm.showError("Necesito el permiso del micrófono para el modo manos libres.")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = vm.manosLibres,
                    onCheckedChange = { on ->
                        if (!on) {
                            vm.activarManosLibres(false)
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            vm.activarManosLibres(true)
                        } else {
                            permisoManos.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                )
                Text(
                    if (vm.manosLibres) "  Te escucho: di «Hey Tux»" else "  Manos libres apagado",
                    color = TuxText,
                    fontSize = 14.sp,
                )
            }
            Text(
                "Con manos libres, Tux deja el micrófono abierto y espera «Hey Tux». " +
                    "Después del saludo, di lo que quieres. Necesita el permiso del micrófono y un motor de voz.",
                color = TuxMuted,
                fontSize = 12.sp,
            )
        }

        Section("Voz del teléfono") {
            Text(
                if (vm.listener.disponible()) "Hay un motor de reconocimiento de voz instalado."
                else "No hay motor de reconocimiento de voz. Tux no puede escucharte hasta que instales uno.",
                color = if (vm.listener.disponible()) TuxMint else Color(0xFFFF8A80),
                fontSize = 13.sp,
            )
            Text(
                "En muchos teléfonos el motor es la app de Google. También puedes instalar «Speech Services by Google» " +
                    "y descargar el español sin conexión.",
                color = TuxMuted,
                fontSize = 12.sp,
            )
            OutlinedButton(onClick = {
                runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                    .onFailure { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }) { Text("Ajustes de voz del teléfono") }
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(Intent("android.speech.tts.engine.INSTALL_TTS_DATA"))
                }.onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                }
            }) { Text("Instalar datos de voz") }
        }

        Section("Tu voz") {
            Text(
                "Graba las 5 frases en voz alta y clara, cerca del micrófono. Tux mide tu tono y tu " +
                    "timbre y habla con una voz parecida a la tuya. Todo se queda en el teléfono.",
                color = TuxMuted,
                fontSize = 13.sp,
            )
            vm.voiceProfile.prompts().forEachIndexed { index, frase ->
                Text(
                    "${if (frase in grabadas) "✓" else "${index + 1}."} $frase",
                    color = if (frase in grabadas) TuxMint else TuxText,
                    fontSize = 13.sp,
                )
            }
            if (vm.recording) {
                Text("Lee ahora: ${vm.recordingPrompt}", color = TuxAmber, fontSize = 13.sp)
            }
            Button(
                onClick = { vm.recordSample(20) },
                enabled = !vm.recording,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text(if (vm.recording) "  Grabando… ${(vm.recordLevel * 100).toInt()}%" else "  Grabar muestra")
            }
            Text("${samples.size} muestras grabadas.", color = TuxMuted, fontSize = 12.sp)

            vm.perfilVoz?.let { perfil ->
                Text(
                    "Tu voz medida: tono ${perfil.tono.toInt()} Hz, inclinación " +
                        "${String.format("%.1f", perfil.inclinacion)} dB por octava.",
                    color = TuxMint,
                    fontSize = 12.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = vm.usarMiVoz, onCheckedChange = { vm.cambiarMiVoz(it) })
                    Text(
                        if (vm.usarMiVoz) "  Hablar con mi voz" else "  Voz del sistema",
                        color = TuxText,
                        fontSize = 14.sp,
                    )
                }
            } ?: Text(
                "Graba al menos una frase para que Tux pueda hablar con tu voz.",
                color = TuxMuted,
                fontSize = 12.sp,
            )
        }

        Section("Registro de errores") {
            var log by remember { mutableStateOf(Registro.leer(context)) }
            var aviso by remember { mutableStateOf<String?>(null) }
            Text(
                "Aquí se guarda lo que pasa dentro de Tux: cargas del modelo, memoria baja y " +
                    "errores. Si el chat se cierra solo, abre esta pantalla y comparte el texto.",
                color = TuxMuted,
                fontSize = 12.sp,
            )
            Text(
                log.ifBlank { "(sin errores registrados)" }.takeLast(4000),
                color = TuxText,
                fontSize = 10.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .background(TuxSurface, RoundedCornerShape(10.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
            )
            aviso?.let { Text(it, color = TuxMint, fontSize = 11.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { log = Registro.leer(context) }) { Text("Actualizar") }
                OutlinedButton(onClick = {
                    val texto = log.ifBlank { "(sin errores)" }
                    runCatching {
                        val portapapeles = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        portapapeles.setPrimaryClip(ClipData.newPlainText("Registro de Tux", texto))
                        aviso = "Copiado al portapapeles."
                    }
                }) { Text("Copiar") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val texto = log.ifBlank { "(sin errores)" }
                    runCatching {
                        val enviar = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Registro de errores de Tux")
                            putExtra(Intent.EXTRA_TEXT, texto)
                        }
                        context.startActivity(Intent.createChooser(enviar, "Compartir el registro"))
                    }
                }) { Text("Compartir") }
                OutlinedButton(onClick = {
                    Registro.borrar(context)
                    log = ""
                    aviso = "Registro borrado."
                }) { Text("Borrar", color = Color(0xFFFF8A80)) }
            }
        }

        Section("Permisos") {
            Text(
                if (AccessibilityBridge.isReady()) "Accesibilidad activa: Tux puede leer y pulsar la pantalla."
                else "Accesibilidad apagada: Tux no puede pulsar por ti todavía.",
                color = if (AccessibilityBridge.isReady()) TuxMint else Color(0xFFFF8A80),
                fontSize = 13.sp,
            )
            OutlinedButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }) { Text("Abrir accesibilidad") }
            OutlinedButton(onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName)),
                )
            }) { Text("Quitar ahorro de batería") }
        }

        Section("Pantalla de bloqueo y servicio") {
            var servicio by remember { mutableStateOf(Guardia.activo(context)) }
            var bloqueo by remember { mutableStateOf(Guardia.bloqueo(context)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = servicio,
                    onCheckedChange = {
                        servicio = it
                        Guardia.guardar(context, activo = it, bloqueo = bloqueo)
                    },
                )
                Text("  Mantener Tux en marcha", color = TuxText, fontSize = 14.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = bloqueo,
                    onCheckedChange = { on ->
                        bloqueo = on
                        if (on && !Settings.canDrawOverlays(context)) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:" + context.packageName),
                                    ),
                                )
                            }
                        }
                        Guardia.guardar(context, activo = servicio || on, bloqueo = on)
                        if (servicio || on) servicio = true
                    },
                )
                Text("  Pantalla de bloqueo de Tux", color = TuxText, fontSize = 14.sp)
            }
            Text(
                "El candado de Tux se pinta encima del candado de Android: hora, cara y dos atajos. " +
                    "El PIN del sistema sigue igual. Pide el permiso de dibujar sobre otras apps.",
                color = TuxMuted,
                fontSize = 12.sp,
            )
            OutlinedButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + context.packageName),
                        ),
                    )
                }
            }) { Text("Permiso para dibujar encima") }
        }

        TextButton(onClick = onClose) { Text("Cerrar", color = TuxMuted) }
    }
}

/** Name of a picked file, to keep it when it is copied. */
private fun nombreDe(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = TuxText)
        content()
    }
}

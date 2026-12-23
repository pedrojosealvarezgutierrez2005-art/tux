package com.tux.assistant.server

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.tux.assistant.TuxApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

/**
 * Tux as a server. The phone listens on the local network (or its own hotspot),
 * another device opens the page, and only a device with a paired token can chat.
 */
class TuxServer(private val app: TuxApp, private val port: Int = 8765) {

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val acceso = AccesoInternet(port)
    private var internetJob: Job? = null

    /** Public address while the router forwards the port, for example http://81.44.2.9:8765 */
    private val _publica = MutableStateFlow<String?>(null)
    val publica: StateFlow<String?> = _publica.asStateFlow()

    private val _abriendoInternet = MutableStateFlow(false)
    val abriendoInternet: StateFlow<Boolean> = _abriendoInternet.asStateFlow()

    private val _errorInternet = MutableStateFlow<String?>(null)
    val errorInternet: StateFlow<String?> = _errorInternet.asStateFlow()

    private val prefs = app.getSharedPreferences("tux", Context.MODE_PRIVATE)

    /** When true, the server opens itself to the internet as soon as there is Wi-Fi with internet. */
    private val _auto = MutableStateFlow(prefs.getBoolean(KEY_AUTO, true))
    val auto: StateFlow<Boolean> = _auto.asStateFlow()

    private var redCallback: ConnectivityManager.NetworkCallback? = null

    /** Turns the automatic mode on or off. Off closes the public access. */
    fun setAuto(value: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO, value).apply()
        _auto.value = value
        if (value) intentarInternet() else cerrarInternet()
    }

    /** Opens the internet access when it is possible. Stays local and silent when not. */
    fun intentarInternet() {
        if (!_running.value || !_auto.value) return
        if (_publica.value != null || _abriendoInternet.value) return
        if (!hayInternetPorWifi()) return
        conectar(silencioso = true)
    }

    /** Asks the router to forward the port, so another network can reach this phone. */
    fun abrirInternet() = conectar(silencioso = false)

    private fun conectar(silencioso: Boolean) {
        if (_publica.value != null || _abriendoInternet.value) return
        internetJob = app.appScope.launch {
            _abriendoInternet.value = true
            _errorInternet.value = null
            val result = acceso.abrir()
            _publica.value = result.getOrNull()
            val fallo = result.exceptionOrNull()?.message
            _errorInternet.value = when {
                result.isSuccess -> null
                silencioso && fallo != null -> "Sin salida a internet: Tux sigue en tu red local."
                else -> fallo
            }
            _abriendoInternet.value = false
        }
    }

    /** Internet only goes through Wi-Fi, because UPnP asks the router of that network. */
    private fun hayInternetPorWifi(): Boolean = runCatching {
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        esWifi(caps)
    }.getOrDefault(false)

    private fun esWifi(caps: NetworkCapabilities): Boolean =
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)

    /** Watches the network: opens the access when Wi-Fi comes back, closes it when it goes. */
    private fun vigilarRed() {
        if (redCallback != null) return
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                intentarInternet()
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                if (esWifi(caps)) intentarInternet()
            }

            override fun onLost(network: Network) {
                if (!hayInternetPorWifi()) cerrarInternet()
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
        redCallback = callback
    }

    private fun dejarDeVigilar() {
        redCallback?.let { callback ->
            runCatching {
                app.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(callback)
            }
        }
        redCallback = null
    }

    fun cerrarInternet() {
        internetJob?.cancel()
        internetJob = null
        app.appScope.launch { acceso.cerrar() }
        _publica.value = null
        _errorInternet.value = null
        _abriendoInternet.value = false
    }

    /**
     * Starts the server. It runs on this phone only: no other machine, no licence and no cost.
     * Returns false when the port cannot be opened.
     */
    fun start(): Boolean {
        if (_running.value) return true
        acceptJob = app.appScope.launch {
            try {
                val socket = ServerSocket(port).apply { reuseAddress = true }
                serverSocket = socket
                _running.value = true
                vigilarRed()
                intentarInternet()
                while (isActive) {
                    val client = try {
                        socket.accept()
                    } catch (t: Throwable) {
                        break
                    }
                    app.appScope.launch { client.use { handle(it) } }
                }
            } catch (t: Throwable) {
                _running.value = false
            } finally {
                _running.value = false
            }
        }
        return true
    }

    fun stop() {
        dejarDeVigilar()
        cerrarInternet()
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        _running.value = false
    }

    private suspend fun handle(client: Socket) {
        client.soTimeout = 30_000
        val input = BufferedInputStream(client.getInputStream())
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val path = parts[1].substringBefore('?')

        val headers = HashMap<String, String>()
        var length = 0
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                headers[key] = value
                if (key == "content-length") length = value.toIntOrNull() ?: 0
            }
        }
        val body = if (length > 0) readBody(input, length.coerceAtMost(1_000_000)) else ""

        when {
            method == "GET" && path == "/" ->
                respond(client, 200, "text/html; charset=utf-8", WebUi.page.toByteArray())

            method == "GET" && path == "/api/info" -> {
                val info = JSONObject()
                    .put("name", "Tux")
                    .put("model", "local")
                    .put("needs_pairing", app.pairing.devices().isEmpty())
                    .put("ready", app.brain.isReady)
                respondJson(client, 200, info.toString())
            }

            method == "POST" && path == "/api/pair" -> {
                val json = runCatching { JSONObject(body) }.getOrNull()
                val code = json?.optString("code").orEmpty()
                val name = json?.optString("name").orEmpty()
                val token = app.pairing.pair(code, name)
                if (token == null) {
                    respondJson(client, 403, JSONObject().put("error", "Código incorrecto o vencido.").toString())
                } else {
                    respondJson(client, 200, JSONObject().put("token", token).toString())
                }
            }

            method == "POST" && path == "/api/chat" -> {
                val token = headers["x-tux-token"].orEmpty()
                if (!app.pairing.isPaired(token)) {
                    respondJson(client, 401, JSONObject().put("error", "Dispositivo no vinculado.").toString())
                    return
                }
                val text = runCatching { JSONObject(body).optString("text") }.getOrDefault("")
                if (text.isBlank()) {
                    respondJson(client, 400, JSONObject().put("error", "Falta el texto.").toString())
                    return
                }
                val reply = try {
                    app.brain.ask(text)
                } catch (t: Throwable) {
                    respondJson(client, 500, JSONObject().put("error", t.message ?: "Error").toString())
                    return
                }
                respondJson(client, 200, JSONObject().put("reply", reply).toString())
            }

            method == "GET" && path == "/api/health" ->
                respondJson(client, 200, """{"ok":true}""")

            else -> respondJson(client, 404, """{"error":"no encontrado"}""")
        }
    }

    private fun respondJson(client: Socket, status: Int, json: String) {
        respond(client, status, "application/json; charset=utf-8", json.toByteArray())
    }

    private fun respond(client: Socket, status: Int, type: String, body: ByteArray) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Error"
        }
        val head = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $type\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        runCatching {
            val out: OutputStream = client.getOutputStream()
            out.write(head.toByteArray())
            out.write(body)
            out.flush()
        }
    }

    private fun readLine(input: InputStream): String? {
        val buffer = StringBuilder()
        while (true) {
            val byte = input.read()
            if (byte == -1) return if (buffer.isEmpty()) null else buffer.toString()
            if (byte == '\n'.code) break
            if (byte != '\r'.code) buffer.append(byte.toChar())
            if (buffer.length > 8192) return buffer.toString()
        }
        return buffer.toString()
    }

    private fun readBody(input: InputStream, length: Int): String {
        val data = ByteArray(length)
        var read = 0
        while (read < length) {
            val count = input.read(data, read, length - read)
            if (count <= 0) break
            read += count
        }
        return String(data, 0, read)
    }

    companion object {
        private const val KEY_AUTO = "server_auto"

        fun localIp(): String? {
            return runCatching {
                NetworkInterface.getNetworkInterfaces()
                    .toList()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { it.isSiteLocalAddress }
                    ?.hostAddress
            }.getOrNull()
        }
    }
}

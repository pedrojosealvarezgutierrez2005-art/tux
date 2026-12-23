package com.tux.assistant.server

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL

/**
 * Opens the phone's server to the internet through the router.
 *
 * The phone asks the router (UPnP) to forward one TCP port to itself, then
 * reads the public address. There is no external server and no cost. It needs
 * a Wi-Fi router with UPnP on; mobile data has no router to ask.
 */
class AccesoInternet(private val port: Int) {

    private var control: String? = null
    private var tipo: String? = null

    /** Returns the public address, for example http://81.44.2.9:8765 */
    suspend fun abrir(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val local = TuxServer.localIp()
                ?: error("El teléfono no está en una red Wi-Fi.")
            val lugares = descubrir()
            if (lugares.isEmpty()) error("No encontré el router. Usa Wi-Fi con UPnP activado.")

            var elegido: Upnp.Servicio? = null
            for (lugar in lugares) {
                val xml = descargar(lugar) ?: continue
                val servicio = Upnp.parsearServicio(xml, lugar) ?: continue
                if (mapear(servicio, local)) {
                    elegido = servicio
                    break
                }
            }
            val servicio = elegido
                ?: error("El router no aceptó abrir el puerto. Activa UPnP en el router.")
            control = servicio.control
            tipo = servicio.tipo

            val ip = Upnp.ipDeRespuesta(
                soap(servicio.control, servicio.tipo, "GetExternalIPAddress", Upnp.cuerpoIp(servicio.tipo)).orEmpty(),
            ) ?: ipPublica()
            ip?.let { Result.success("http://$it:$port") }
                ?: error("El router abrió el puerto, pero no dio la dirección pública.")
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /** Removes the port from the router. Safe to call when nothing is open. */
    suspend fun cerrar() = withContext(Dispatchers.IO) {
        val c = control ?: return@withContext
        val t = tipo ?: return@withContext
        runCatching { soap(c, t, "DeletePortMapping", Upnp.cuerpoBorrado(t, port)) }
        control = null
        tipo = null
    }

    private fun mapear(servicio: Upnp.Servicio, local: String): Boolean {
        val cuerpo = Upnp.cuerpoMapeo(servicio.tipo, local, port)
        if (soap(servicio.control, servicio.tipo, "AddPortMapping", cuerpo) != null) return true
        // Error 718: the router already has this port. Replace it.
        soap(servicio.control, servicio.tipo, "DeletePortMapping", Upnp.cuerpoBorrado(servicio.tipo, port))
        return soap(servicio.control, servicio.tipo, "AddPortMapping", cuerpo) != null
    }

    /** Finds the gateways that answer the UPnP search. */
    private fun descubrir(): List<String> {
        val mensaje = "M-SEARCH * HTTP/1.1\r\n" +
            "HOST: 239.255.255.250:1900\r\n" +
            "MAN: \"ssdp:discover\"\r\n" +
            "MX: 2\r\n" +
            "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n"
        val lugares = LinkedHashSet<String>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 1200
                val data = mensaje.toByteArray()
                val destino = InetAddress.getByName("239.255.255.250")
                socket.send(DatagramPacket(data, data.size, destino, 1900))
                val limite = System.currentTimeMillis() + 3500
                val buffer = ByteArray(4096)
                while (System.currentTimeMillis() < limite && lugares.size < 4) {
                    val paquete = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(paquete)
                    } catch (t: Throwable) {
                        break
                    }
                    val respuesta = String(paquete.data, 0, paquete.length)
                    respuesta.lineSequence()
                        .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                        ?.substringAfter(':')
                        ?.trim()
                        ?.let(lugares::add)
                }
            }
        }
        return lugares.toList()
    }

    private fun descargar(url: String): String? = runCatching {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            requestMethod = "GET"
        }
        val code = connection.responseCode
        val body = if (code in 200..299) {
            connection.inputStream.bufferedReader().use { it.readText() }
        } else {
            null
        }
        connection.disconnect()
        body
    }.getOrNull()

    private fun soap(control: String, tipo: String, accion: String, cuerpo: String): String? = runCatching {
        val connection = (URL(control).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
            setRequestProperty("SOAPAction", "\"$tipo#$accion\"")
        }
        connection.outputStream.use { it.write(cuerpo.toByteArray()) }
        val code = connection.responseCode
        val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
            ?.bufferedReader()?.use { it.readText() }
        connection.disconnect()
        if (code in 200..299) body.orEmpty() else null
    }.getOrNull()

    private fun ipPublica(): String? = runCatching {
        val connection = (URL("https://api.ipify.org").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
        }
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        text.trim().takeIf { Regex("^[0-9a-fA-F:.]+$").matches(it) }
    }.getOrNull()
}

/** The XML of the router, without an XML library. */
object Upnp {

    data class Servicio(val tipo: String, val control: String)

    private val conocido = Regex("urn:schemas-upnp-org:service:WAN(?:IP|PPP)Connection:1")

    fun parsearServicio(xml: String, base: String): Servicio? {
        val urlBase = Regex("(?is)<URLBase>(.*?)</URLBase>").find(xml)?.groupValues?.get(1)?.trim()
            ?.takeIf { it.startsWith("http") }
        val origen = urlBase ?: base
        for (bloque in Regex("(?is)<service>(.*?)</service>").findAll(xml)) {
            val contenido = bloque.groupValues[1]
            val tipo = Regex("(?is)<serviceType>(.*?)</serviceType>").find(contenido)
                ?.groupValues?.get(1)?.trim() ?: continue
            if (!conocido.matches(tipo)) continue
            val ruta = Regex("(?is)<controlURL>(.*?)</controlURL>").find(contenido)
                ?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val control = runCatching { URL(URL(origen), ruta).toString() }.getOrNull() ?: continue
            return Servicio(tipo, control)
        }
        return null
    }

    fun cuerpoMapeo(tipo: String, ipLocal: String, puerto: Int, descripcion: String = "Tux"): String =
        sobre(
            tipo,
            "AddPortMapping",
            "<NewRemoteHost></NewRemoteHost>" +
                "<NewExternalPort>$puerto</NewExternalPort>" +
                "<NewProtocol>TCP</NewProtocol>" +
                "<NewInternalPort>$puerto</NewInternalPort>" +
                "<NewInternalClient>$ipLocal</NewInternalClient>" +
                "<NewEnabled>1</NewEnabled>" +
                "<NewPortMappingDescription>${escapar(descripcion)}</NewPortMappingDescription>" +
                "<NewLeaseDuration>0</NewLeaseDuration>",
        )

    fun cuerpoBorrado(tipo: String, puerto: Int): String =
        sobre(
            tipo,
            "DeletePortMapping",
            "<NewRemoteHost></NewRemoteHost>" +
                "<NewExternalPort>$puerto</NewExternalPort>" +
                "<NewProtocol>TCP</NewProtocol>",
        )

    fun cuerpoIp(tipo: String): String = sobre(tipo, "GetExternalIPAddress", "")

    fun ipDeRespuesta(xml: String): String? =
        Regex("(?is)<NewExternalIPAddress>(.*?)</NewExternalIPAddress>").find(xml)
            ?.groupValues?.get(1)?.trim()
            ?.takeIf { it.isNotEmpty() && it != "0.0.0.0" }

    private fun sobre(tipo: String, accion: String, cuerpo: String): String =
        "<?xml version=\"1.0\"?>" +
            "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">" +
            "<s:Body><u:$accion xmlns:u=\"$tipo\">$cuerpo</u:$accion></s:Body></s:Envelope>"

    private fun escapar(texto: String): String =
        texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
}

package com.tux.assistant.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpnpTest {

    private val descripcion = """
        <root xmlns="urn:schemas-upnp-org:device-1-0">
          <URLBase>http://192.168.1.1:5000</URLBase>
          <device>
            <deviceList>
              <device>
                <serviceList>
                  <service>
                    <serviceType>urn:schemas-upnp-org:service:WANIPConnection:1</serviceType>
                    <controlURL>/ctl/IPConn</controlURL>
                  </service>
                </serviceList>
              </device>
            </deviceList>
          </device>
        </root>
    """.trimIndent()

    @Test
    fun findsTheControlAddress() {
        val servicio = Upnp.parsearServicio(descripcion, "http://192.168.1.1:5000/rootDesc.xml")
        assertEquals("urn:schemas-upnp-org:service:WANIPConnection:1", servicio?.tipo)
        assertEquals("http://192.168.1.1:5000/ctl/IPConn", servicio?.control)
    }

    @Test
    fun resolvesRelativeAddressFromTheDescriptionUrl() {
        val xml = descripcion.replace("<URLBase>http://192.168.1.1:5000</URLBase>", "")
        val servicio = Upnp.parsearServicio(xml, "http://192.168.1.1:5000/rootDesc.xml")
        assertEquals("http://192.168.1.1:5000/ctl/IPConn", servicio?.control)
    }

    @Test
    fun acceptsThePppServiceAndIgnoresOthers() {
        val xml = """
            <root><service>
              <serviceType>urn:schemas-upnp-org:service:Layer3Forwarding:1</serviceType>
              <controlURL>/l3f</controlURL>
            </service><service>
              <serviceType>urn:schemas-upnp-org:service:WANPPPConnection:1</serviceType>
              <controlURL>/ppp</controlURL>
            </service></root>
        """.trimIndent()
        val servicio = Upnp.parsearServicio(xml, "http://10.0.0.1/desc.xml")
        assertEquals("urn:schemas-upnp-org:service:WANPPPConnection:1", servicio?.tipo)
        assertEquals("http://10.0.0.1/ppp", servicio?.control)
    }

    @Test
    fun buildsTheMappingBody() {
        val cuerpo = Upnp.cuerpoMapeo("urn:schemas-upnp-org:service:WANIPConnection:1", "192.168.1.40", 8765)
        assertTrue(cuerpo.contains("<NewExternalPort>8765</NewExternalPort>"))
        assertTrue(cuerpo.contains("<NewInternalClient>192.168.1.40</NewInternalClient>"))
        assertTrue(cuerpo.contains("<NewProtocol>TCP</NewProtocol>"))
        assertTrue(cuerpo.contains("u:AddPortMapping"))
    }

    @Test
    fun readsThePublicAddressAndRejectsZero() {
        val ok = "<NewExternalIPAddress>81.44.2.9</NewExternalIPAddress>"
        assertEquals("81.44.2.9", Upnp.ipDeRespuesta(ok))
        assertNull(Upnp.ipDeRespuesta("<NewExternalIPAddress>0.0.0.0</NewExternalIPAddress>"))
    }
}

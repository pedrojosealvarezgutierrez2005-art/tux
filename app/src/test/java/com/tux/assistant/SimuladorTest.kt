package com.tux.assistant

import android.app.Application
import android.app.role.RoleManager
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import com.tux.assistant.core.Ordenes
import com.tux.assistant.launcher.PantallaInicio
import com.tux.assistant.terminal.Salida
import com.tux.assistant.terminal.TerminalEnv
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * A small phone made on the computer. Robolectric gives the app a copy of Android
 * on the JVM, so the launcher, the terminal commands and the order layer run
 * without a real phone. No network and no microphone: those need the real phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SimuladorTest {

    private val app: Application get() = RuntimeEnvironment.getApplication()

    private fun corre(linea: String): String = runBlocking {
        when (val salida = TerminalEnv(app).ejecutar(linea)) {
            is Salida.Texto -> salida.texto
            Salida.Limpiar -> "(pantalla limpia)"
        }
    }

    private fun inicio(paquete: String): ResolveInfo =
        ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = paquete
                name = "$paquete.Inicio"
            }
        }

    @Test(timeout = 120_000)
    fun `el launcher sabe si es la pantalla de inicio`() {
        val paquete = app.packageName

        // The phone answers with MIUI: Tux is not the home app.
        assertFalse(
            "Con otro inicio, Tux no debe decir que lo es",
            PantallaInicio.esTux(paquete) { inicio("com.miui.home") },
        )
        // The phone answers with Tux: the check passes.
        assertTrue(
            "Con Tux como inicio, la comprobación debe pasar",
            PantallaInicio.esTux(paquete) { inicio(paquete) },
        )
        // No home app at all: not Tux.
        assertFalse(PantallaInicio.esTux(paquete) { null })

        // Android 10 and newer ask for the home role when the phone offers it.
        val gestor = app.getSystemService(RoleManager::class.java)
        Shadows.shadowOf(gestor).addAvailableRole(RoleManager.ROLE_HOME)
        val intento = PantallaInicio.intentRol(app)
        assertNotNull("Debe haber un intento de rol de inicio", intento)
        assertTrue("El intento debe pedir el rol de inicio", intento!!.action == "android.app.role.action.REQUEST_ROLE")

        // With the role already held there is nothing to ask for.
        Shadows.shadowOf(gestor).addHeldRole(RoleManager.ROLE_HOME)
        assertTrue("Con el rol ya dado no se pide otra vez", PantallaInicio.intentRol(app) == null)
    }

    @Test(timeout = 120_000)
    fun `la terminal escribe y lee archivos`() {
        assertTrue(corre("pwd").endsWith("/home"))
        corre("mkdir simulacro")
        corre("cd simulacro")
        assertTrue(corre("pwd").endsWith("/simulacro"))
        corre("echo hola simulador > nota.txt")
        val nota = corre("cat nota.txt")
        assertTrue("cat debe devolver el texto escrito, fue: $nota", nota.contains("hola simulador"))
        assertTrue(corre("ls").contains("nota.txt"))
        corre("cd ..")
        corre("rm -r simulacro")
    }

    @Test(timeout = 120_000)
    fun `los comandos nuevos estan en la ayuda y en la lista`() {
        val ayuda = corre("help")
        assertTrue("help debe nombrar el diagnostico", ayuda.contains("diagnostico"))
        assertTrue("help debe nombrar el comando inicio", ayuda.contains("inicio"))
        // The summary must not print the same block twice.
        assertTrue("help repite el bloque de aviso", ayuda.split("Aviso y red:").size == 2)

        val todos = corre("comandos")
        assertTrue(todos.contains("ARCHIVOS"))
        assertTrue(todos.contains("diagnostico"))
        assertTrue(todos.contains("inicio"))
        assertTrue(todos.contains("termux-battery-status"))
    }

    @Test(timeout = 120_000)
    fun `el comando inicio responde`() {
        val inicio = corre("inicio")
        assertTrue(inicio, inicio.startsWith("pantalla de inicio:"))
    }

    @Test(timeout = 120_000)
    fun `las ordenes en espanol llegan sin modelo`() = runBlocking {
        val ordenes = Ordenes(app)
        // A question goes to the model.
        assertTrue(ordenes.responder("como estas") == null)
        assertTrue(ordenes.responder("que es un kernel") == null)
        // An order does not: it stops here.
        assertNotNull("abre la calculadora debe ser una orden", ordenes.responder("abre la calculadora"))
        // Notes work without the model.
        assertTrue(ordenes.responder("recuerda comprar pan")!!.isNotBlank())
        assertTrue(ordenes.responder("que recuerdas")!!.contains("pan"))
    }
}

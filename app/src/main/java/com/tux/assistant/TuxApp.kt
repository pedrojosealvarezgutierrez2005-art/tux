package com.tux.assistant

import android.app.Application
import com.tux.assistant.core.Brain
import com.tux.assistant.core.Registro
import com.tux.assistant.server.PairingStore
import com.tux.assistant.server.TuxServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class TuxApp : Application() {

    lateinit var brain: Brain
        private set

    lateinit var pairing: PairingStore
        private set

    lateinit var server: TuxServer
        private set

    val appScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    override fun onCreate() {
        super.onCreate()

        // The system log is closed to normal apps. Keep the reason of a close here,
        // so the user can read it in Ajustes → Registro de errores.
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { hilo, fallo ->
            Registro.fallo(this, fallo)
            anterior?.uncaughtException(hilo, fallo)
        }
        Registro.anotar(this, "Tux arrancó")

        brain = Brain(this)
        pairing = PairingStore(this)
        server = TuxServer(this)
    }
}

package com.tux.assistant

import android.app.Application
import com.tux.assistant.core.Brain
import com.tux.assistant.license.Licencia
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

    lateinit var licencia: Licencia
        private set

    val appScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    override fun onCreate() {
        super.onCreate()
        brain = Brain(this)
        pairing = PairingStore(this)
        licencia = Licencia(this)
        server = TuxServer(this)
    }
}

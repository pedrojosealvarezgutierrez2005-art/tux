package com.tux.assistant

import android.content.ComponentCallbacks2
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tux.assistant.core.Registro
import com.tux.assistant.ui.TuxScreen
import com.tux.assistant.ui.TuxTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Registro.anotar(this, "Chat abierto")
        enableEdgeToEdge()
        setContent {
            TuxTheme {
                TuxScreen()
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            Registro.anotar(this, "Memoria baja (nivel $level)")
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Registro.anotar(this, "El sistema pide memoria (onLowMemory)")
    }

    override fun onDestroy() {
        Registro.anotar(this, if (isFinishing) "Chat cerrado" else "Chat recreado")
        super.onDestroy()
    }
}

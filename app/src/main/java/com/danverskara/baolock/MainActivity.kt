package com.danverskara.baolock

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    lateinit var store: Store

    /** Decrypted secrets — only non-null while unlocked and on screen. */
    val session = mutableStateOf<VaultData?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, no screen recording, blank thumbnail in Recent apps.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        store = Store(this)
        if (store.isSetUp && store.failures >= MAX_ATTEMPTS) {
            Wiper.wipe(this)
            return
        }
        setContent { BaoTheme { Root(this) } }
    }

    /** Lock immediately whenever the app leaves the screen. */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) lock()
    }

    fun lock() {
        session.value = null
    }
}

@Composable
fun BaoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF4FD1C5),
            onPrimary = Color(0xFF00201D),
            secondary = Color(0xFF9FB3C8),
            background = Color(0xFF101418),
            surface = Color(0xFF101418),
            surfaceVariant = Color(0xFF1C2329),
            error = Color(0xFFFF6B6B),
        ),
        content = content,
    )
}

@Composable
fun Root(act: MainActivity) {
    var setUp by remember { mutableStateOf(act.store.isSetUp) }
    val s = act.session.value
    when {
        !setUp -> SetupFlow(act) { data ->
            act.session.value = data
            setUp = true
        }
        s == null -> LockScreen(act) { act.session.value = it }
        else -> HomeScreen(act, s)
    }
}

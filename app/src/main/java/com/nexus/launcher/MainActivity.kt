package com.nexus.launcher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.nexus.launcher.ui.NexusLauncherApp

class MainActivity : ComponentActivity() {
    /** Incremented every time the Home button is pressed while the launcher is already open. */
    var homeSignal by mutableIntStateOf(0)
        private set

    /** Receives results of legacy startActivityForResult calls (widget configuration). */
    var activityResultHandler: ((Int, Int, Intent?) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NexusLauncherApp(activity = this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homeSignal += 1
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        activityResultHandler?.invoke(requestCode, resultCode, data)
    }
}

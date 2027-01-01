package com.nexus.launcher

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.nexus.launcher.data.LauncherStore
import com.nexus.launcher.ui.NexusLauncherApp

/** Portrait only unless the user allowed rotation in the settings. */
fun orientationFor(allowRotation: Boolean): Int =
    if (allowRotation) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

class MainActivity : ComponentActivity() {
    /** Incremented every time the Home button is pressed while the launcher is already open: show the desktop. */
    var homeSignal by mutableIntStateOf(0)
        private set

    /** Incremented when the NEXUS icon is tapped while the launcher is already open: show the main menu. */
    var menuSignal by mutableIntStateOf(0)
        private set

    /** True when this start came from the NEXUS icon (and not from the Home button). */
    var startedFromIcon: Boolean = false
        private set

    /** Receives results of legacy startActivityForResult calls (widget configuration). */
    var activityResultHandler: ((Int, Int, Intent?) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startedFromIcon = intent?.let { it.hasCategory(Intent.CATEGORY_LAUNCHER) && !it.hasCategory(Intent.CATEGORY_HOME) } == true
        requestedOrientation = orientationFor(LauncherStore(this).loadSettings().allowRotation)
        enableEdgeToEdge()
        setContent { NexusLauncherApp(activity = this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        when {
            intent.hasCategory(Intent.CATEGORY_HOME) -> homeSignal += 1
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) -> menuSignal += 1
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        activityResultHandler?.invoke(requestCode, resultCode, data)
    }
}

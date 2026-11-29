package com.rostomusic.app

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import android.os.Build
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.rostomusic.app.ui.AppViewModel
import com.rostomusic.app.ui.RostoApp
import com.rostomusic.app.ui.onboarding.audioPermission
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val app: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            // Pick up files added or removed since the last launch.
            handleIntent(intent)
        }
        setContent { RostoApp(app) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.settings.mapNotNull { it?.smoothDisplay }.distinctUntilChanged().collect { fastestRefresh(it) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Pick up files added or removed while the app was away, including ones Android has not indexed.
        if (ContextCompat.checkSelfPermission(this, audioPermission()) == PackageManager.PERMISSION_GRANTED) {
            app.library.watchMediaStore(applicationContext)
            app.library.refreshOnReturn()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /**
     * Skins like MIUI keep apps at 60 Hz unless they ask: a mode id is a firm request (the rate alone is
     * often ignored). Same resolution, its fastest rate; 0 gives the choice back to the system.
     */
    private fun fastestRefresh(on: Boolean) {
        @Suppress("DEPRECATION") val d = (if (Build.VERSION.SDK_INT >= 30) runCatching { display }.getOrNull() else null) ?: windowManager.defaultDisplay
        val cur = d?.mode
        val best = if (on && cur != null) d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }.maxByOrNull { it.refreshRate } else null
        window.attributes = window.attributes.also { it.preferredDisplayModeId = best?.modeId ?: 0; it.preferredRefreshRate = best?.refreshRate ?: 0f }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) == true) app.expandPlayer()
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "open_player"
    }
}

package com.vinyl

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vinyl.settings.AppTheme
import com.vinyl.player.NowPlayingViewModel
import com.vinyl.settings.SettingsViewModel
import com.vinyl.shared.ui.VinylTheme

// Android instantiates this manifest entry point.
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as VinylApplication).appContainer
        if (savedInstanceState == null) openExternalAudio(intent, fromCreate = true)
        setContent {
            val settings: SettingsViewModel = viewModel(factory = appContainer.settingsViewModelFactory)
            val preferences by settings.uiState.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (preferences.theme) {
                AppTheme.SYSTEM -> systemDark
                AppTheme.LIGHT -> false
                AppTheme.DARK -> true
            }
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                val barDark = if (preferences.isLoading) systemDark else isDark
                bars.isAppearanceLightStatusBars = !barDark
                bars.isAppearanceLightNavigationBars = !barDark
            }
            if (preferences.isLoading) {
                // Hold main UI until stored theme loads to avoid flashing the wrong theme (SB-005).
                VinylTheme(isDarkTheme = systemDark) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
                }
            } else {
                VinylTheme(isDarkTheme = isDark) {
                    AppNavHost(
                        appContainer = appContainer,
                        settings = settings,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openExternalAudio(intent, fromCreate = false)
    }

    private fun openExternalAudio(intent: Intent, fromCreate: Boolean) {
        val uri = intent.findExternalAudioUri(fromCreate) ?: return
        val factory = (application as VinylApplication).appContainer.nowPlayingViewModelFactory
        ViewModelProvider(this, factory)[NowPlayingViewModel::class.java].playExternalAudio(uri)
    }
}

internal fun Intent.findExternalAudioUri(fromCreate: Boolean): Uri? {
    if (action != Intent.ACTION_VIEW) return null
    if (fromCreate && (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null
    if (type?.startsWith("audio/", ignoreCase = true) == false) return null
    return data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT }
}

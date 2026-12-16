package com.vinyl

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vinyl.settings.AppTheme
import com.vinyl.settings.SettingsViewModel
import com.vinyl.shared.ui.VinylTheme

// Android instantiates this manifest entry point.
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as VinylApplication).appContainer
        setContent {
            val settings: SettingsViewModel = viewModel(factory = appContainer.settingsViewModelFactory)
            val preferences by settings.uiState.collectAsStateWithLifecycle()
            val isDark = when (preferences.theme) {
                AppTheme.SYSTEM -> isSystemInDarkTheme()
                AppTheme.LIGHT -> false
                AppTheme.DARK -> true
            }
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = !isDark
                bars.isAppearanceLightNavigationBars = !isDark
            }
            VinylTheme(isDarkTheme = isDark) {
                    AppNavHost(
                        appContainer = appContainer,
                        settings = settings,
                    )
            }
        }
    }
}

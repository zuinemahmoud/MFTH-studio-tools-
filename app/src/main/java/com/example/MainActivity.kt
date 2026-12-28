package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai.configureAppCheck
import com.example.ui.StudioViewModel
import com.example.ui.screens.PulseForgeRoot
import com.example.ui.theme.PulseForgeAppTheme
import com.example.ui.theme.ThemeCatalog

class MainActivity : ComponentActivity() {
    private val viewModel: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // App Check doit être configuré avec l'Intent de lancement avant l'UI ou tout appel Firebase.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val themeTokens = ThemeCatalog.byId(uiState.themeId)

            LaunchedEffect(themeTokens.isLight) {
                val style = if (themeTokens.isLight) {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            PulseForgeAppTheme(
                tokens = themeTokens,
                textScaleFactor = uiState.textScaleFactor,
                lowPowerMode = uiState.lowPowerMode,
            ) {
                PulseForgeRoot(viewModel = viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForeground()
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppBackground()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppStop(isChangingConfigurations)
    }
}

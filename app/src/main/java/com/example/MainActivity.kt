package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ai.configureAppCheck
import com.example.ui.StudioViewModel
import com.example.ui.screens.PulseForgeRoot
import com.example.ui.theme.PulseForgeAppTheme

class MainActivity : ComponentActivity() {
    private val viewModel: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // App Check doit être configuré avec l'Intent de lancement avant l'UI ou tout appel Firebase.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            PulseForgeAppTheme {
                PulseForgeRoot(viewModel = viewModel)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.onAppBackground()
    }
}

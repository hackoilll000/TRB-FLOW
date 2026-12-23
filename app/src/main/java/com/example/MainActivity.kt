package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.FreefallViewModel
import com.example.ui.navigation.FreefallAppShell
import com.example.ui.theme.FreefallTheme

class MainActivity : ComponentActivity() {
    private val viewModel: FreefallViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.checkRemotePolicy(showFeedback = false)
        viewModel.checkGitHubUpdate()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            FreefallTheme(themePreference = settings.themePreference) {
                FreefallAppShell(
                    viewModel = viewModel,
                    onExitApp = { finishAffinity() },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemStatus()
        viewModel.restorePersistentServices()
    }
}

package io.github.hackoilll000.trbflow

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hackoilll000.trbflow.core.security.IntegrityStatus
import io.github.hackoilll000.trbflow.ui.FreefallViewModel
import io.github.hackoilll000.trbflow.ui.components.BetaDisclaimerGate
import io.github.hackoilll000.trbflow.ui.components.RemoteControlGate
import io.github.hackoilll000.trbflow.ui.components.TamperBlockedScreen
import io.github.hackoilll000.trbflow.ui.navigation.FreefallNavHost
import io.github.hackoilll000.trbflow.ui.theme.TrbFlowTheme

class MainActivity : ComponentActivity() {
    private val viewModel: FreefallViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            TrbFlowTheme(darkTheme = true) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val settings by viewModel.settings.collectAsStateWithLifecycle()
                    val remotePolicy by viewModel.remotePolicy.collectAsStateWithLifecycle()

                    if (viewModel.integrityStatus.status == IntegrityStatus.TAMPER_DETECTED) {
                        TamperBlockedScreen(reason = viewModel.integrityStatus.message)
                    } else if (remotePolicy.killSwitchTriggered) {
                        RemoteControlGate(message = remotePolicy.bannerMessage)
                    } else if (!settings.betaDisclaimerAccepted) {
                        BetaDisclaimerGate(onAccept = viewModel::acceptBetaDisclaimer)
                    } else {
                        FreefallNavHost(viewModel = viewModel)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshDiagnostics()
    }
}

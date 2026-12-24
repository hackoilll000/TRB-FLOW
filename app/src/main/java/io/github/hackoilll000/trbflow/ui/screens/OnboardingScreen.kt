package io.github.hackoilll000.trbflow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TrbSectionCard(
                title = "1. Grant Accessibility & Mic",
                subtitle = "So TRB Flow hears your voice offline and taps ZArchiver / File Explorer.",
                icon = Icons.Filled.RocketLaunch,
            ) {
                Text("Open Permissions → Enable Microphone & TRB Flow Accessibility Service.")
            }
        }
        item {
            TrbSectionCard(
                title = "2. Download Light Offline Packs",
                subtitle = "Keep the APK small, download GGUF brains & Vosk Hindi/English inside Offline Hub.",
            ) {
                Text("Even without downloading a GGUF model, built-in offline routing immediately handles ZArchiver code writing, gallery search, sketching & app launching.")
            }
        }
        item {
            TrbSectionCard(
                title = "3. Speak Naturally in Hindi / Hinglish / English",
                subtitle = "Example: \"ZArchiver kholo aur python calculator code likh\"",
            ) {
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                    Text("Got It — Return to Assistant")
                }
            }
        }
        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

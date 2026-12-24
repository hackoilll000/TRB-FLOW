package io.github.hackoilll000.trbflow.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.hackoilll000.trbflow.ui.components.TrbSectionCard

@Composable
fun PrivacySecurityScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TrbSectionCard(
                title = "Privacy & Play Protect Architecture",
                subtitle = "Minimal permissions, scoped MediaStore storage, and keystore encryption.",
                icon = Icons.Filled.Security,
            ) {
                Text("• Removed Permissions: READ_SMS, RECEIVE_SMS, SEND_SMS, READ_CALL_LOG, BIND_NOTIFICATION_LISTENER_SERVICE, REQUEST_INSTALL_PACKAGES, QUERY_ALL_PACKAGES, and legacy broad external storage.")
                Spacer(modifier = Modifier.height(6.dp))
                Text("• Scoped Storage: All files created by TRB Flow (Python/HTML/Kotlin/Notes & Drawings) save via Android MediaStore to Documents/TRB Flow/ and Pictures/TRB Flow/.")
                Spacer(modifier = Modifier.height(6.dp))
                Text("• Zero-Trust Safety Gate: Masks password fields automatically and pauses sensitive financial or destructive prompts.")
                Spacer(modifier = Modifier.height(6.dp))
                Text("• Encrypted Keystore: Provider API keys never leave EncryptedSharedPreferences and are redacted from logs.")
            }
        }
    }
}

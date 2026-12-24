package io.github.hackoilll000.trbflow.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.hackoilll000.trbflow.core.permissions.RestrictedPermissionHelper
import io.github.hackoilll000.trbflow.core.permissions.RestrictedPermissionType

/**
 * Guided Android 13+ Restricted Settings / Enhanced Confirmation onboarding sheet.
 *
 * Tracks [permissionType] enablement on every [Lifecycle.Event.ON_RESUME]:
 * - Step 1: Prompts the user to open the permission settings page and tap the toggle once.
 *   (Seeing "App was denied access" once on sideloaded APKs unlocks "Allow restricted settings".)
 * - Step 2: Shown automatically if the user returns from Step 1 with the permission still disabled.
 *   Walks them through opening App Info -> 3-dot menu (or bottom of screen) -> "Allow restricted settings"
 *   -> unlock screen -> re-enable the toggle.
 * - Automatically closes and invokes [onPermissionGranted] as soon as ON_RESUME detects it enabled.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionSetupSheet(
    permissionType: RestrictedPermissionType,
    onDismiss: () -> Unit,
    onPermissionGranted: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var isEnabled by remember(permissionType) {
        mutableStateOf(RestrictedPermissionHelper.isPermissionEnabled(context, permissionType))
    }
    var openedPermissionOnce by rememberSaveable(permissionType.name) { mutableStateOf(false) }
    var openedAppInfo by rememberSaveable(permissionType.name) { mutableStateOf(false) }

    // Automatically close & proceed as soon as ON_RESUME confirms the permission is active
    LaunchedEffect(isEnabled) {
        if (isEnabled) {
            onPermissionGranted()
            onDismiss()
        }
    }

    DisposableEffect(lifecycleOwner, permissionType) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isEnabled = RestrictedPermissionHelper.isPermissionEnabled(context, permissionType)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (isEnabled) return

    val showStepTwo = openedPermissionOnce

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Enable ${permissionType.displayTitle}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (RestrictedPermissionHelper.isAndroid13Plus()) {
                            "Android 13+ Guided Setup for ${permissionType.serviceLabel}"
                        } else {
                            "Enable ${permissionType.serviceLabel} in system settings"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            // Step 1 Card
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(
                    1.dp,
                    if (!showStepTwo) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (openedPermissionOnce) Icons.Filled.CheckCircle else Icons.Filled.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (showStepTwo) {
                                "Step 1: Try the toggle once (Done)"
                            } else {
                                "Step 1: Open Settings & tap the toggle once"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Text(
                        text = when (permissionType) {
                            RestrictedPermissionType.ACCESSIBILITY ->
                                "Tap below → Accessibility → \"TRB Flow Interaction Engine\" → tap switch once.\nAgar Android \"App was denied access / Restricted setting\" dikhaye, OK tap karke wapas aayein (is se Step 2 unlock hoga)."
                            RestrictedPermissionType.SYSTEM_ALERT_WINDOW ->
                                "Tap below → Display over other apps → \"TRB Flow\" ko ON karein.\nAgar Restricted Settings block dikhe, OK tap karke wapas aayein to unlock Step 2."
                            RestrictedPermissionType.NOTIFICATION_LISTENER ->
                                "Tap below → Notification Access → \"TRB Flow\" ko Allow karein."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Button(
                        onClick = {
                            openedPermissionOnce = true
                            RestrictedPermissionHelper.openPermissionSettings(context, permissionType)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("setup_sheet_step1_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (openedAppInfo) {
                                "Return to ${permissionType.displayTitle} & Enable"
                            } else {
                                "Open ${permissionType.displayTitle}"
                            },
                        )
                    }
                }
            }

            // Step 2 Card: Appears cleanly when user returns from Step 1 with permission still disabled
            AnimatedVisibility(visible = showStepTwo) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("setup_sheet_step2_card"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Step 2: Unlock Restricted Settings (Android 13+)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Text(
                            text = "Note: Android OS blocks auto-bypass for security. Follow these 10-sec official steps:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "1. Tap \"Open App Info\" below.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = "2. Stock/Samsung/Pixel: Tap top-right 3-dot menu (⋮) → \"Allow restricted settings\".\nXiaomi/Redmi/Realme/Vivo: Scroll to bottom → tap \"Allow restricted settings\".",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                text = "3. Verify PIN / Fingerprint, return here & toggle ON.\n(Without Accessibility: Voice, Settings, Chrome, YouTube, Files & Clipboard Coder STILL work!)",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }

                        Button(
                            onClick = {
                                openedAppInfo = true
                                RestrictedPermissionHelper.openAppInfoSettings(context)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("setup_sheet_app_info_button"),
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Open App Info")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!showStepTwo && RestrictedPermissionHelper.isAndroid13Plus()) {
                    OutlinedButton(
                        onClick = {
                            openedPermissionOnce = true
                            openedAppInfo = true
                            RestrictedPermissionHelper.openAppInfoSettings(context)
                        },
                        modifier = Modifier.testTag("setup_sheet_direct_app_info"),
                    ) {
                        Text("Already Blocked? Open App Info")
                    }
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("setup_sheet_close"),
                ) {
                    Text("Close")
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

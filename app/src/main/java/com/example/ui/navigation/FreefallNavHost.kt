package com.example.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.FreefallViewModel
import com.example.ui.components.SessionStatePill
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.LiveSessionScreen
import com.example.ui.screens.ModelManagerScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PermissionsScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TaskHistoryScreen

enum class FreefallRoute(
    val route: String,
    val title: String,
    val selectedIcon: ImageVector? = null,
    val unselectedIcon: ImageVector? = null,
) {
    ASSISTANT("assistant", "Assistant", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    MODELS("models", "Models", Icons.Filled.Hub, Icons.Outlined.Hub),
    MORE("more", "More", Icons.Filled.Tune, Icons.Outlined.Tune),
    LIVE_SESSION("live_session", "Live Session"),
    HISTORY("history", "History"),
    PERMISSIONS("permissions", "Permissions"),
    PRIVACY("privacy", "Privacy & Keys"),
    SETTINGS("settings", "Settings"),
    DIAGNOSTICS("diagnostics", "Diagnostics"),
    REPO_SCANNER("repo_scanner", "Repo Scanner"),
    ABOUT("about", "About & Credits"),
}

private val TopLevelTabs = listOf(
    FreefallRoute.ASSISTANT,
    FreefallRoute.MODELS,
    FreefallRoute.MORE,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FreefallAppShell(
    viewModel: FreefallViewModel,
    onExitApp: () -> Unit = {},
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val hardware by viewModel.hardware.collectAsStateWithLifecycle()
    val tasks by viewModel.filteredTasks.collectAsStateWithLifecycle()
    val allTasks by viewModel.tasks.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val installedModels by viewModel.installedModels.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val hfState by viewModel.hfState.collectAsStateWithLifecycle()
    val localRuntime by viewModel.localRuntime.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val providerStatuses by viewModel.providerTestStatus.collectAsStateWithLifecycle()
    val testingProviderId by viewModel.providerTestingId.collectAsStateWithLifecycle()
    val secretRefreshTick by viewModel.secretRefreshTick.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val isOverlayRunning by viewModel.isOverlayRunning.collectAsStateWithLifecycle()
    val cursorTelemetry by viewModel.cursorTelemetry.collectAsStateWithLifecycle()
    val cursorStylePack by viewModel.cursorStylePack.collectAsStateWithLifecycle()
    val voicePackStates by viewModel.voicePackStates.collectAsStateWithLifecycle()
    val bgVoiceRunning by viewModel.bgVoiceRunning.collectAsStateWithLifecycle()
    val bgVoicePaused by viewModel.bgVoicePaused.collectAsStateWithLifecycle()
    val bgVoiceTranscript by viewModel.bgVoiceTranscript.collectAsStateWithLifecycle()
    val bgVoiceStatus by viewModel.bgVoiceStatus.collectAsStateWithLifecycle()
    val bgVoiceError by viewModel.bgVoiceError.collectAsStateWithLifecycle()
    val capturedFrameCount by viewModel.capturedFrameCount.collectAsStateWithLifecycle()
    val bannerMessage by viewModel.uiBannerMessage.collectAsStateWithLifecycle()
    val hfProbeResult by viewModel.hfProbeResult.collectAsStateWithLifecycle()
    val isProbingHf by viewModel.isProbingHf.collectAsStateWithLifecycle()
    val remotePolicyState by viewModel.remotePolicyState.collectAsStateWithLifecycle()
    val isScanningRepo by viewModel.isScanningRepo.collectAsStateWithLifecycle()
    val repoScanError by viewModel.repoScanError.collectAsStateWithLifecycle()
    val repoScanResult by viewModel.repoScanResult.collectAsStateWithLifecycle()
    val githubUpdateRepo by viewModel.githubUpdateRepo.collectAsStateWithLifecycle()
    val isCheckingGitHubUpdate by viewModel.isCheckingGitHubUpdate.collectAsStateWithLifecycle()
    val githubUpdateInfo by viewModel.githubUpdateInfo.collectAsStateWithLifecycle()
    val githubUpdateMessage by viewModel.githubUpdateMessage.collectAsStateWithLifecycle()
    val dismissedGitHubUpdateTag by viewModel.dismissedGitHubUpdateTag.collectAsStateWithLifecycle()
    val showBetaDialogFromSettings = remember { androidx.compose.runtime.mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(bannerMessage) {
        val msg = bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearBanner()
    }

    // 0. Anti-tamper APK signature integrity lockout
    if (viewModel.integrityReport.status == com.example.core.security.IntegrityStatus.TAMPER_DETECTED) {
        LaunchedEffect(Unit) { viewModel.shutDownServicesOnTamper() }
        com.example.ui.components.TamperBlockedScreen(
            message = viewModel.integrityReport.message,
            onExit = onExitApp,
        )
        return
    }

    // 1. Remote control blocking gate (facility disabled / mandatory update / future access notice)
    if (remotePolicyState.evaluation.mode != com.example.domain.remote.RemoteGateMode.NONE) {
        com.example.ui.components.RemoteControlBlockingScreen(
            evaluation = remotePolicyState.evaluation,
            isChecking = remotePolicyState.isChecking,
            onOpenUrl = viewModel::openExternalHttpsUrl,
            onCheckAgain = { viewModel.checkRemotePolicy(showFeedback = true) },
            onExit = onExitApp,
        )
        return
    }

    // 2. Beta Disclaimer & Terms & Conditions gate (first launch or updated terms version)
    if (settings.betaTermsAcceptedVersion < com.example.ui.components.CURRENT_BETA_TERMS_VERSION ||
        showBetaDialogFromSettings.value
    ) {
        val reviewing = settings.betaTermsAcceptedVersion >= com.example.ui.components.CURRENT_BETA_TERMS_VERSION
        com.example.ui.components.BetaDisclaimerScreen(
            alreadyAccepted = reviewing,
            onSubscribeChannel = {
                viewModel.openExternalHttpsUrl(com.example.ui.screens.CREATOR_YOUTUBE_SUBSCRIBE_URL)
            },
            onAccept = {
                if (!reviewing) viewModel.acceptBetaTerms()
                showBetaDialogFromSettings.value = false
            },
            onExit = {
                if (reviewing) showBetaDialogFromSettings.value = false else onExitApp()
            },
        )
        return
    }

    if (!settings.onboardingCompleted) {
        OnboardingScreen(
            permissions = permissions,
            settings = settings,
            onSubscribeChannel = {
                viewModel.openExternalHttpsUrl(com.example.ui.screens.CREATOR_YOUTUBE_SUBSCRIBE_URL)
            },
            onRefreshPermissions = viewModel::refreshSystemStatus,
            onContinue = { viewModel.completeOnboarding() },
        )
        return
    }

    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: FreefallRoute.ASSISTANT.route
    val isTopLevel = TopLevelTabs.any { it.route == currentRoute }
    val currentScreen = FreefallRoute.entries.firstOrNull { it.route == currentRoute } ?: FreefallRoute.ASSISTANT

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (currentRoute == FreefallRoute.ASSISTANT.route) "TRB Flow" else currentScreen.title,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            if (currentRoute == FreefallRoute.ASSISTANT.route) {
                                androidx.compose.material3.Surface(
                                    modifier = Modifier.padding(start = 8.dp),
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = "BETA",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    },
                    navigationIcon = {
                        if (!isTopLevel) {
                            IconButton(onClick = { navController.popBackStack() }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        if (isTopLevel) {
                            SessionStatePill(state = session.state, modifier = Modifier.padding(end = 12.dp))
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            },
            bottomBar = {
                if (!useRail && isTopLevel) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        TopLevelTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon!! else tab.unselectedIcon!!,
                                        contentDescription = tab.title,
                                    )
                                },
                                label = { Text(tab.title) },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail && isTopLevel) {
                    NavigationRail(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        TopLevelTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon!! else tab.unselectedIcon!!,
                                        contentDescription = tab.title,
                                    )
                                },
                                label = { Text(tab.title) },
                            )
                        }
                    }
                }

                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val optionalBanner = remotePolicyState.evaluation.optionalBanner
                    val showBanner = optionalBanner != null &&
                        remotePolicyState.bannerDismissedForVersion != remotePolicyState.policy.latestVersionCode
                    if (showBanner && optionalBanner != null) {
                        com.example.ui.components.OptionalUpdateBanner(
                            message = optionalBanner,
                            updateUrl = remotePolicyState.evaluation.actionUrl,
                            onOpenUrl = viewModel::openExternalHttpsUrl,
                            onDismiss = viewModel::dismissUpdateBanner,
                            modifier = Modifier.widthIn(max = 720.dp),
                        )
                    }

                    // Automatic Update Available Pop-Out Dialog (GitHub release or remote recommended update)
                    val activeGitHubUpdate = githubUpdateInfo?.takeIf {
                        it.updateRequired && it.latestTag != dismissedGitHubUpdateTag
                    }
                    if (activeGitHubUpdate != null) {
                        com.example.ui.components.UpdateAvailablePopOutDialog(
                            title = "Update Available",
                            versionLabel = activeGitHubUpdate.latestTag,
                            message = activeGitHubUpdate.message,
                            downloadUrl = activeGitHubUpdate.downloadUrl,
                            assetName = activeGitHubUpdate.assetName,
                            onUpdateNow = { url ->
                                viewModel.openExternalHttpsUrl(url)
                                viewModel.dismissGitHubUpdatePopup()
                            },
                            onDismiss = viewModel::dismissGitHubUpdatePopup,
                        )
                    } else if (showBanner && optionalBanner != null && remotePolicyState.evaluation.actionUrl.isNotBlank()) {
                        com.example.ui.components.UpdateAvailablePopOutDialog(
                            title = "Update Recommended",
                            versionLabel = "v${remotePolicyState.policy.latestVersionCode}",
                            message = optionalBanner,
                            downloadUrl = remotePolicyState.evaluation.actionUrl,
                            onUpdateNow = { url ->
                                viewModel.openExternalHttpsUrl(url)
                                viewModel.dismissUpdateBanner()
                            },
                            onDismiss = viewModel::dismissUpdateBanner,
                        )
                    }
                    NavHost(
                        navController = navController,
                        startDestination = FreefallRoute.ASSISTANT.route,
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxSize(),
                    ) {
                        composable(FreefallRoute.ASSISTANT.route) {
                            AssistantScreen(
                                settings = settings,
                                session = session,
                                permissions = permissions,
                                localRuntime = localRuntime,
                                installedModelCount = installedModels.size,
                                isListening = isListening,
                                partialTranscript = partialTranscript,
                                voiceError = voiceError,
                                onSelectMode = viewModel::setExecutionMode,
                                onToggleTts = viewModel::toggleTtsEnabled,
                                onRetryLoadModel = viewModel::retryLoadOfflineModel,
                                onSubmitPrompt = viewModel::submitPrompt,
                                onStartVoice = viewModel::startVoiceInput,
                                onStopVoice = viewModel::stopVoiceInput,
                                onEmergencyStop = viewModel::emergencyStop,
                                onConfirmAction = viewModel::respondConfirmation,
                                onOpenLiveSession = { navController.navigate(FreefallRoute.LIVE_SESSION.route) },
                                onOpenModels = { navigateTab(FreefallRoute.MODELS.route) },
                                onEnableAccessibility = viewModel::openAccessibilitySettings,
                            )
                        }
                        composable(FreefallRoute.MODELS.route) {
                            ModelManagerScreen(
                                settings = settings,
                                providers = viewModel.providerDescriptors,
                                providerStatuses = providerStatuses,
                                testingProviderId = testingProviderId,
                                secretRefreshTick = secretRefreshTick,
                                hardware = hardware,
                                hfState = hfState,
                                downloads = downloads,
                                installedModels = installedModels,
                                localRuntime = localRuntime,
                                maskedSecret = viewModel::maskedSecret,
                                hasSecret = viewModel::hasSecret,
                                onSelectProvider = viewModel::selectProvider,
                                onUpdateEndpoint = viewModel::updateProviderEndpoint,
                                onSaveSecret = viewModel::saveSecret,
                                onTestProvider = viewModel::testProvider,
                                onHfQueryChange = viewModel::updateHfQuery,
                                onHfSearch = viewModel::searchHuggingFace,
                                onHfOpenDetail = viewModel::openHfDetail,
                                onHfDismissDetail = viewModel::dismissHfDetail,
                                onDownloadGguf = viewModel::downloadGgufFile,
                                onPauseDownload = viewModel::pauseDownload,
                                onCancelDownload = viewModel::cancelDownload,
                                onLoadLocalModel = viewModel::loadLocalModel,
                                onUnloadLocalModel = viewModel::unloadLocalModel,
                                onDeleteLocalModel = viewModel::deleteLocalModel,
                                hfProbeResult = hfProbeResult,
                                isProbingHf = isProbingHf,
                                onTestHfConnection = viewModel::testHfDownloadConnection,
                                quickTestReply = session.assistantReply.takeIf { session.prompt == "Say hello in one short sentence." },
                                quickTestError = session.lastError?.message.takeIf { session.prompt == "Say hello in one short sentence." },
                                isQuickTesting = localRuntime.isGenerating && session.prompt == "Say hello in one short sentence.",
                                onQuickTestOfflineAi = viewModel::quickTestOfflineAi,
                                voicePackStates = voicePackStates,
                                bgVoiceRunning = bgVoiceRunning,
                                bgVoicePaused = bgVoicePaused,
                                bgVoiceTranscript = bgVoiceTranscript,
                                bgVoiceStatus = bgVoiceStatus,
                                bgVoiceError = bgVoiceError,
                                micGranted = permissions.microphoneGranted,
                                onDownloadVoicePack = viewModel::downloadVoicePack,
                                onCancelVoicePack = viewModel::cancelVoicePackDownload,
                                onDeleteVoicePack = viewModel::deleteVoicePack,
                                onSelectVoicePack = viewModel::selectVoicePack,
                                onToggleBgVoice = viewModel::setBackgroundVoiceEnabled,
                                onToggleBgVoicePause = viewModel::toggleBgVoicePause,
                                onToggleWakeWord = viewModel::setRequireWakeWord,
                                onAddWakeWord = viewModel::addWakeWord,
                                onRemoveWakeWord = viewModel::removeWakeWord,
                                onResetWakeWords = viewModel::resetDefaultWakeWords,
                                onSelectCursorStyle = viewModel::setCursorStylePack,
                                onPreviewCursor = viewModel::previewAgentCursor,
                            )
                        }
                        composable(FreefallRoute.MORE.route) {
                            MoreScreen(
                                permissions = permissions,
                                hardware = hardware,
                                localRuntime = localRuntime,
                                taskCount = allTasks.size,
                                agentCursorEnabled = settings.agentCursorEnabled,
                                onToggleAgentCursor = viewModel::setAgentCursorEnabled,
                                onPreviewAgentCursor = viewModel::previewAgentCursor,
                                onOpenLiveSession = { navController.navigate(FreefallRoute.LIVE_SESSION.route) },
                                onOpenPermissions = { navController.navigate(FreefallRoute.PERMISSIONS.route) },
                                onOpenHistory = { navController.navigate(FreefallRoute.HISTORY.route) },
                                onOpenPrivacy = { navController.navigate(FreefallRoute.PRIVACY.route) },
                                onOpenSettings = { navController.navigate(FreefallRoute.SETTINGS.route) },
                                onOpenDiagnostics = { navController.navigate(FreefallRoute.DIAGNOSTICS.route) },
                                onOpenRepoScanner = { navController.navigate(FreefallRoute.REPO_SCANNER.route) },
                                onOpenAbout = { navController.navigate(FreefallRoute.ABOUT.route) },
                            )
                        }
                        composable(FreefallRoute.HISTORY.route) {
                            TaskHistoryScreen(
                                tasks = tasks,
                                searchQuery = searchQuery,
                                onSearchChange = { viewModel.searchQuery.value = it },
                                onDeleteTask = viewModel::deleteTask,
                                onClearAll = viewModel::clearAllTasks,
                                onExportText = viewModel::exportTasksText,
                            )
                        }
                        composable(FreefallRoute.LIVE_SESSION.route) {
                            LiveSessionScreen(
                                session = session,
                                localRuntime = localRuntime,
                                telemetry = cursorTelemetry,
                                stylePack = cursorStylePack,
                                permissions = permissions,
                                isListening = isListening,
                                partialTranscript = partialTranscript,
                                voiceError = voiceError,
                                onSubmitPrompt = viewModel::submitPrompt,
                                onStartVoice = viewModel::startVoiceInput,
                                onStopVoice = viewModel::stopVoiceInput,
                                onTogglePause = viewModel::togglePauseResume,
                                onEmergencyStop = viewModel::emergencyStop,
                                onConfirmAction = viewModel::respondConfirmation,
                                onOpenModels = { navigateTab(FreefallRoute.MODELS.route) },
                                onLaunchSystemCursor = viewModel::previewAgentCursor,
                                onEnableAccessibility = viewModel::openAccessibilitySettings,
                            )
                        }
                        composable(FreefallRoute.PERMISSIONS.route) {
                            PermissionsScreen(
                                permissions = permissions,
                                settings = settings,
                                isMiuiLikely = hardware.isMiuiLikely,
                                capturedFrameCount = capturedFrameCount,
                                onRefresh = viewModel::refreshSystemStatus,
                                onStopCapture = viewModel::stopScreenCapture,
                                onOverlayToggle = viewModel::setOverlayEnabled,
                            )
                        }
                        composable(FreefallRoute.PRIVACY.route) {
                            PrivacySecurityScreen(
                                settings = settings,
                                installedApps = installedApps,
                                secretRefreshTick = secretRefreshTick,
                                maskedSecret = viewModel::maskedSecret,
                                hasSecret = viewModel::hasSecret,
                                onSaveSecret = viewModel::saveSecret,
                                onDeleteSecret = viewModel::deleteSecret,
                                onClearAllSecrets = viewModel::clearAllSecrets,
                                onToggleConfirmations = viewModel::setRequireConfirmations,
                                onToggleScreenshots = viewModel::setSendScreenshots,
                                onToggleOfflineOnly = viewModel::setOfflineOnlyMode,
                                onToggleSaveHistory = viewModel::setSaveTaskHistory,
                                onToggleExcludedPackage = viewModel::toggleExcludedPackage,
                                onClearLogs = viewModel::clearDiagnosticLogs,
                                onClearHistory = viewModel::clearAllTasks,
                            )
                        }
                        composable(FreefallRoute.SETTINGS.route) {
                            SettingsScreen(
                                settings = settings,
                                onSetTheme = viewModel::setTheme,
                                onSetLanguages = viewModel::setLanguages,
                                onSetTts = viewModel::setTts,
                                onTestSpeak = viewModel::testSpeak,
                                onSetCaptureTuning = viewModel::setCaptureTuning,
                                onSetLocalCtx = viewModel::setLocalContextLength,
                                onSetOverlay = viewModel::setOverlayEnabled,
                                onOpenPermissions = { navController.navigate(FreefallRoute.PERMISSIONS.route) },
                                onOpenPrivacy = { navController.navigate(FreefallRoute.PRIVACY.route) },
                                onOpenDiagnostics = { navController.navigate(FreefallRoute.DIAGNOSTICS.route) },
                                onReopenOnboarding = viewModel::reopenOnboarding,
                                remotePolicyState = remotePolicyState,
                                onCheckRemotePolicy = { viewModel.checkRemotePolicy(showFeedback = true) },
                                onSaveRemoteEndpoint = viewModel::saveRemotePolicyEndpoint,
                                onOpenBetaDisclaimer = { showBetaDialogFromSettings.value = true },
                            )
                        }
                        composable(FreefallRoute.DIAGNOSTICS.route) {
                            DiagnosticsScreen(
                                hardware = hardware,
                                permissions = permissions,
                                localRuntime = localRuntime,
                                isOverlayRunning = isOverlayRunning,
                                logs = logs,
                                onRefresh = viewModel::refreshSystemStatus,
                                onExportLogs = viewModel::exportDiagnosticLogs,
                                onClearLogs = viewModel::clearDiagnosticLogs,
                            )
                        }
                        composable(FreefallRoute.REPO_SCANNER.route) {
                            com.example.ui.screens.RepoScannerScreen(
                                isScanning = isScanningRepo,
                                scanError = repoScanError,
                                result = repoScanResult,
                                onScan = viewModel::scanRepository,
                                onOpenUrl = viewModel::openExternalHttpsUrl,
                            )
                        }
                        composable(FreefallRoute.ABOUT.route) {
                            com.example.ui.screens.AboutCreditsScreen(
                                integrityReport = viewModel.integrityReport,
                                performanceProfile = viewModel.performanceProfile,
                                githubUpdateRepo = githubUpdateRepo,
                                isCheckingGitHubUpdate = isCheckingGitHubUpdate,
                                githubUpdateMessage = githubUpdateMessage,
                                onSaveGitHubUpdateRepo = viewModel::saveGitHubUpdateRepo,
                                onCheckGitHubUpdate = { viewModel.checkGitHubUpdate(it) },
                                onOpenUrl = viewModel::openExternalHttpsUrl,
                                onOpenRepoScanner = { navController.navigate(FreefallRoute.REPO_SCANNER.route) },
                                onNotify = viewModel::postBanner,
                            )
                        }
                    }
                }
            }
        }
    }
}

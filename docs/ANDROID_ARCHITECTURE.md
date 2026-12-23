# Android Architecture & Known Limitations

## Layer Structure
Inside `app/src/main/java/com/example/`:
- `core/` — typed domain models (`FreefallModels.kt`), Keystore AES-256-GCM vault (`KeystoreSecretStore.kt`), `SecretRedactor.kt`, `SanitizedLogger.kt`, `DeviceDiagnostics.kt`, `PermissionStatusHelper.kt`, Room database (`FreefallDatabase.kt`).
- `data/` — DataStore settings (`SettingsRepository.kt`), Room task history (`TaskRepository.kt`), local GGUF model registry (`LocalModelRepository.kt`).
- `domain/` — `CommandParser.kt`, `SafetyGate.kt`, `DecisionEngine.kt`, `AIProvider.kt`, `OpenAICompatibleProvider.kt`, `AnthropicProvider.kt`, `GeminiFirebaseNoticeProvider.kt`, `ProviderRegistry.kt`, `HuggingFaceApiClient.kt`, `ModelDownloadManager.kt`, `GgufInspector.kt`, `LocalGgufRuntime.kt`, `AgentOrchestrator.kt`.
- `platform/` — `FreefallAccessibilityService.kt`, `NativeAndroidInteractionEngine.kt`, `ScreenCaptureService.kt`, `VoiceController.kt`, `FloatingOverlayService.kt`, `InstalledAppsHelper.kt`.
- `ui/` — `FreefallTheme` (Precision Obsidian & Electric Cyan-Teal, bundled `Space Grotesk` / `Inter` / `JetBrains Mono`), `FreefallViewModel.kt`, reusable safety components, adaptive `FreefallAppShell` (`NavigationBar` / `NavigationRail`), and 10 Compose screens.

## Known Limitations
1. **Built-in Google Gemini disabled**: Firebase AI Logic was declined during setup; no direct Gemini REST bypass or hardcoded API key is included.
2. **Native `llama.cpp` runtime (`libllama.so`) unbundled**: The Hugging Face browser, resumable downloader, SHA-256 verifier, and GGUF binary header inspector are live and real, while on-device token execution requires linking a compiled ARM64 `libllama.so` JNI module.
3. **Android platform restrictions**: Password fields are strictly blocked; apps using `FLAG_SECURE` block MediaProjection frames; MIUI 12.5 may restrict background services unless Battery Saver is set to *No restrictions*.
4. **MCP server deferred**: No unauthenticated network server is opened on Android.
5. **Emulator/Device verification**: Automated tests run via Robolectric on JVM; physical Xiaomi Redmi Note 9 Pro (Android 11 / MIUI 12.5) testing must be performed directly on hardware.

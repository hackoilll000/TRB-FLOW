# Feature Parity Matrix

| Feature | Upstream Freefall | Android Implementation | Status | Limitations |
| --- | --- | --- | --- | --- |
| Line-by-line streaming command parser | Python + Rust (`lines`) | `CommandParser.kt` | Complete | Desktop-only verbs (`drag`, `hover`, `exec`) rejected. |
| 0–1000 normalized screen grid | Yes | `CommandParser.kt` + `FreefallAccessibilityService.kt` | Complete | Coordinate accuracy depends on active display insets. |
| Centralized safety gate | `safety/gate.py` | `SafetyGate.kt` | Complete | Heuristic/keyword based; no LLM decider enabled by default. |
| Dry-Run / Guide / Assisted / Takeover modes | Yes | `ExecutionMode` + `SafetyGate` | Complete | Dry-Run is default. Takeover requires manual Pause/Stop toggle. |
| OpenAI / OpenRouter / Ollama / LM Studio / vLLM / Custom HTTP | Yes | `OpenAICompatibleProvider.kt` | Complete | LAN endpoints require user IP; cleartext HTTP allowed for local servers. |
| Anthropic Claude SSE streaming | Yes | `AnthropicProvider.kt` | Complete | Requires user-supplied Anthropic API key. |
| Google Gemini | Direct key / Live | `GeminiFirebaseNoticeProvider.kt` | Unavailable (declined) | User declined Firebase setup; no API key embedded. |
| Screen capture (MediaProjection) | ScreenCaptureKit | `ScreenCaptureService.kt` | Complete | Requires one-session system consent; no auto-restart on revoke. |
| Accessibility UI tree & gestures | AX API / UIA | `FreefallAccessibilityService.kt` | Complete | Password nodes skipped; some apps restrict automated input. |
| Push-to-talk voice + TTS | Local/cloud STT | `VoiceController.kt` | Complete | EN/HI/BN language tags; offline STT depends on device packs. |
| Floating overlay pill | Swift companion | `FloatingOverlayService.kt` | Complete | Requires `SYSTEM_ALERT_WINDOW` permission. |
| Encrypted API key vault | macOS Keychain | `KeystoreSecretStore.kt` | Complete | Android Keystore AES-256-GCM; excluded from backups. |
| Task history | Local files | Room (`TaskRepository.kt`) | Complete | Searchable, exportable (redacted), no screenshots saved. |
| Hugging Face GGUF Store | N/A (Android addition) | `HuggingFaceApiClient.kt` + `ModelDownloadManager.kt` | Complete | Real Hub discovery, resumable downloads, SHA-256 & GGUF header checks. |
| On-device GGUF inference | Ollama/vLLM external | `LocalGgufRuntime.kt` | Partial | Downloader & header verifier work; native `libllama.so` JNI backend is not bundled in this build. |
| MCP server | `freefall mcp` | Deferred | Not supported in v1 | Documented for future authenticated opt-in phase. |

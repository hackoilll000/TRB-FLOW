# Freefall Android Source Audit

Upstream repository inspected: `https://github.com/walidboulanouar/freefall.git` (cloned read-only during build audit).
License: **MIT License** — Copyright (c) 2026 Freefall contributors.
Status: **Unofficial native Android port** — not an official release of the upstream project.

| Upstream Component | Original Path(s) | Decision | Android Replacement / Notes |
| --- | --- | --- | --- |
| Wire protocol schema | `protocol/freefall-protocol.v1.json`, `protocol/README.md` | ADAPT | Modes (`dry-run`, `guide`, `background`, `drive`), error codes, and observation rules preserved as typed Kotlin models (`FreefallModels.kt`). |
| Line command grammar | `src/freefall/commands.py`, `clients/brain/lines/src/commands.rs` | ADAPT | Ported to `CommandParser.kt` with 0–1000 normalized grid, streaming `LineParser`, aliases, element IDs, and rejection of desktop-only/shell verbs. |
| Safety gate & deny rules | `src/freefall/safety/gate.py`, `clients/brain/gate/src/deny.rs` | ADAPT | Ported to `SafetyGate.kt` (destructive shell deny regex, password blocking, multilingual risk keywords EN/HI/BN/Hinglish, always-ask gate). |
| Secret redactor | `src/freefall/redact.py` | ADAPT | Ported to `SecretRedactor.kt` (Bearer/Basic, `sk-`, `hf_`, `AIza`, query tokens, URL user:pass). |
| Dual-speed decision model | `src/freefall/decide/base.py`, `src/freefall/decide/local.py` | ADAPT | Reimplemented in `DecisionEngine.kt` with explicitly labeled offline heuristic fallback. |
| Thin HTTP provider clients | `src/freefall/providers/openai_compatible.py`, `anthropic.py` | REIMPLEMENT | Native OkHttp SSE streaming adapters (`OpenAICompatibleProvider.kt`, `AnthropicProvider.kt`). |
| Built-in Gemini provider | `src/freefall/providers/gemini.py` | EXCLUDE (this build) | User declined Firebase AI Logic setup; `GeminiFirebaseNoticeProvider.kt` shows an honest notice instead of embedding keys. |
| Local Codex/ChatGPT CLI | `src/freefall/providers/chatgpt.py` | EXCLUDE | Desktop CLI OAuth subprocess is unavailable on unrooted Android. |
| macOS/Windows/Linux input | `src/freefall/act/quartz.py`, `windows.py`, `ax.py` | REIMPLEMENT | Replaced with `FreefallAccessibilityService.kt` + `NativeAndroidInteractionEngine.kt`. |
| Desktop screen capture | `src/freefall/capture/backends.py`, `capturer.py` | REIMPLEMENT | Replaced with `ScreenCaptureService.kt` (`MediaProjection` + foreground notification + frame hashing). |
| Desktop audio/STT/VAD | `src/freefall/audio/voice.py`, `stt.py`, `vad.py` | REIMPLEMENT | Replaced with `VoiceController.kt` (Android `SpeechRecognizer` + `TextToSpeech`). |
| Desktop companion overlay | `app/Sources/*` (Swift) | REIMPLEMENT | Replaced with optional `FloatingOverlayService.kt` (`WindowManager` draggable pill). |
| MCP server | `src/freefall/mcp/__init__.py` | INVESTIGATE / DEFER | Not exposed in v1 Android build to avoid opening unauthenticated local network ports. |
| Local GGUF discovery | New Android capability | REIMPLEMENT | Real Hugging Face Hub API browser, resumable downloader, SHA-256 & GGUF binary header validator (`GgufInspector.kt`). |
| Rust parity crates | `clients/brain/*` | EXCLUDE (v1) | Native Kotlin logic avoids unnecessary cross-compiled JNI overhead for regex/parsing. |

## Attribution
All copyright and MIT License terms from `walidboulanouar/freefall` are preserved. Newly created Android files live under `app/src/main/java/com/example/`.

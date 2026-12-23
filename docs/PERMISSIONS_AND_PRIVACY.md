# Permissions, Privacy & Security Model

## Declared Permissions (Least Privilege)
- `INTERNET` / `ACCESS_NETWORK_STATE` — AI provider API requests, Hugging Face Hub discovery/downloads, and offline detection.
- `RECORD_AUDIO` — User-initiated push-to-talk speech recognition only. Manual text works if denied.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PROJECTION` — Ongoing visible notification during authorized screen capture.
- `POST_NOTIFICATIONS` — Notification visibility on Android 13+.
- `SYSTEM_ALERT_WINDOW` — Optional floating quick-stop pill via Android Settings.
- `VIBRATE` — Optional tactile feedback.
- `AccessibilityService` — Enabled strictly by the user in Android Settings; skips all `isPassword` fields.

## Security Safeguards
- **Android Keystore AES-256-GCM**: All API keys and Hugging Face tokens are encrypted at rest inside `freefall_secure_keys` (excluded from cloud backup and device transfer).
- **Secret Redaction**: `SecretRedactor` strips Bearer tokens, `sk-`, `hf_`, `AIza`, query tokens, URL credentials, and registered runtime secrets from logs, errors, and exported history.
- **Safety Gate**: Every command passes through `SafetyGate.evaluate(...)`. Destructive shell patterns and password fields are hard-blocked; credentials, payments, sends, and deletions pause for explicit user confirmation. Silence/timeout never approves an action.
- **Path Confinement**: Hugging Face downloads resolve canonically inside `filesDir/models/` and verify GGUF header magic bytes (`GGUF`) and SHA-256 OIDs when provided by the Hub. No repository code is ever downloaded or executed.

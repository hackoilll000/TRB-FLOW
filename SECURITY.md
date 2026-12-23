# Security Policy

## Reporting a Vulnerability
If you discover a security vulnerability, credential leak, or unsafe automation behavior in TRB Flow, please **do not** disclose it publicly in an issue. Contact the maintainer (**AYUSH MONDAL**) privately through the repository's security advisory flow or YouTube channel contact details.

## Built-In Security & Privacy Protections
- **Password fields skipped:** `FreefallAccessibilityService` ignores password field contents and never logs sensitive input.
- **No silent APK installs:** Updates and scanner downloads always open through standard Android / browser user-consent flows (`REQUEST_INSTALL_PACKAGES` is not declared).
- **HTTPS-only remote policy & links:** `RemoteControlManager` rejects `http://`, `file://`, and `javascript:` URLs.
- **Secret redaction:** `SecretRedactor` masks API tokens inside logs; optional API keys are encrypted via Android Keystore (`KeystoreSecretStore`).
- **APK signing certificate integrity check:** `AppIntegrityGuard` computes the installed APK's SHA-256 signing certificate fingerprint and blocks execution when `PINNED_RELEASE_CERT_SHA256` does not match.
- **Safe ZIP extraction:** `OfflineVoiceModelManager` blocks Zip-Slip path traversal entries during voice-pack unpacking.

## Scope & Limitations
No mobile automation app can be guaranteed 100% immune to all risks. TRB Flow is provided as **beta software**; always review Accessibility permissions and keep confirmation prompts enabled for sensitive actions.

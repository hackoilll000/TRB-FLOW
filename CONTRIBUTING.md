# Contributing to Freefall

Thank you for helping improve Freefall!

## Getting Started
1. Fork this repository and clone it locally.
2. Open in Android Studio or build via CLI:
   ```bash
   ./gradlew :app:testDebugUnitTest --no-daemon
   ./gradlew :app:assembleDebug --no-daemon
   ```
3. Make sure all unit tests pass before submitting a Pull Request.

## Guidelines
- Keep changes focused and well-tested with JUnit / Robolectric tests where logic changes.
- Preserve accessibility (`48dp` minimum touch targets, meaningful `contentDescription` labels).
- Never commit API keys, signing keystores (`.jks`), passwords, or unverified binary blobs.
- Do not add broad storage permissions, silent APK installers, or unapproved trackers.
- Respect third-party trademarks and licenses (credit `AYUSH MONDAL` and upstream open-source dependencies properly).

## Submitting a Pull Request
Fill out `.github/PULL_REQUEST_TEMPLATE.md` describing what changed, why, and how it was tested.

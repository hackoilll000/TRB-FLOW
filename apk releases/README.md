# TRB Flow Release APK & Compressed ZIP

- **Release APK:** `TRB-Flow-v1.0.apk` (~18 MB, R8-minified & resource-shrunk, GitHub <25 MB upload ready)
- **Compressed ZIP:** `TRB-Flow-v1.0-release.zip`
- **Package / App ID:** `io.github.hackoilll000.trbflow`
- **Version:** `1.0` (`versionCode = 1`)
- **Supported Android Versions:** Android 7.0 (`API 24`) to Android 16/17 (`API 37`)
- **APK SHA-256:** `a23ce6656a16def1e91acde165756712418de1724808f9d0eebc6b6765ea4e61`

## What's Updated in This Build
- **All-Android Compatibility (API 24–37+):** Configured `FileProvider` (`content://` URIs) so file opening & code editing never hit `FileUriExposedException` on Android 7–9, and guarded `ModelDownloadService` against Android 14+ foreground service restrictions.
- **No-Accessibility Standard Mode + Clipboard Coder:** Even if Android 13+ Restricted Settings or Play Protect blocks Accessibility on a device, Voice Control, Settings, Chrome, YouTube, Search, Research, File Creation, ZArchiver launching, and automatic **Clipboard code copy** work cleanly without Accessibility.
- **1-Tap Core Permission Setup & Bilingual Hinglish OEM Guide:** Added `Auto-Start All Permissions Setup` (`RequestMultiplePermissions` for Microphone + Notifications) plus clear Hinglish & English step-by-step instructions for Xiaomi HyperOS/MIUI, Samsung OneUI, Realme/OPPO ColorOS, and Stock Android in `PermissionSetupSheet`.
- **Classic Precision Obsidian UI Preserved:** `#0B111A` / `#131C2B` + `#00E5D1` classic console look with **Offline Resource Packs** quick installer (`Vosk 36 MB` + `SmolLM2 135M 105 MB`).

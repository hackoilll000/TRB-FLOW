# TRB Flow Release APK & Compressed ZIP

- **Release APK:** `TRB-Flow-v1.0.apk` (18 MB, R8-minified & resource-shrunk, GitHub <25 MB upload ready)
- **Compressed ZIP:** `TRB-Flow-v1.0-release.zip`
- **GitHub Repository:** `https://github.com/hackoilll000/TRB-FLOW`
- **Also Distributed On:** Orion Store
- **Package / App ID:** `io.github.hackoilll000.trbflow`
- **Version:** `1.0` (`versionCode = 1`)
- **Supported Android Versions:** Android 7.0 (`API 24`) to Android 16/17 (`API 37`)
- **APK SHA-256:** `be71114afd40c91381038fc54483c9196898fcd5ed902e35f3174005cc688f12`

## What's Updated in This Build
- **Emulator & Low-RAM Optimization:** Replaced the heavy 84 MB `material-icons-extended` dependency with lightweight local vectors (`TrbIcons`), moved high-res banner/logo JPGs to `drawable-nodpi` to prevent 4x memory scaling on startup, and marked `microphone` / `touch` hardware features optional (`required="false"`) so virtual emulators and tablets install and launch cleanly.
- **OpenAI Skydive Alternative Branding & Repo Sync:** Updated update checker and repository links to `https://github.com/hackoilll000/TRB-FLOW` with full offline GGUF (`llama.cpp`), Vosk STT, 3D AI cursor, and 8x Turbo Downloader support.
- **All-Android Compatibility (API 24–37+):** Configured `FileProvider` (`content://` URIs) so file opening & code editing never hit `FileUriExposedException` on Android 7–9, and guarded `ModelDownloadService` against Android 14+ foreground service restrictions.
- **No-Accessibility Standard Mode + Clipboard Coder:** Even if Android 13+ Restricted Settings blocks Accessibility on a device, Voice Control, Settings, Chrome, YouTube, Search, Research, File Creation, ZArchiver launching, and automatic **Clipboard code copy** work cleanly without Accessibility.
- **Classic Precision Obsidian UI Preserved:** `#0B111A` / `#131C2B` + `#00E5D1` classic console look with **Offline Resource Packs** quick installer (`Vosk 36 MB` + `SmolLM2 135M 105 MB`).

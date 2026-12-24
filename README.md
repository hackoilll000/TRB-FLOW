# TRB Flow for Android — Offline AI Mobile Cursor, Custom Voice Cues & Universal APK Repo Scanner

<p align="center">
  <strong>Control your Android phone completely offline with custom wake words (<code>fire</code>, <code>ops</code>, <code>trb</code>, <code>teddy</code>), on-device GGUF AI models, a sculpted 3D AI cursor, in-app visual search, mobile document creation, and a Universal Repository APK Scanner.</strong>
</p>

<p align="center">
  <a href="https://youtube.com/@trbfireops?sub_confirmation=1">
    <img src="https://img.shields.io/badge/YouTube-Subscribe%20%40trbfireops-FF0000?style=for-the-badge&logo=youtube&logoColor=white" alt="Subscribe to TRB FireOps on YouTube" />
  </a>
  <a href="https://github.com/hackoilll000">
    <img src="https://img.shields.io/badge/GitHub-hackoilll000-181717?style=for-the-badge&logo=github&logoColor=white" alt="Ayush Mondal on GitHub" />
  </a>
  <img src="https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose" />
  <img src="https://img.shields.io/badge/Status-Beta-F59E0B?style=for-the-badge" alt="Beta Status" />
</p>

---

## Why the Name "TRB Flow"?

**TRB Flow** connects creator **AYUSH MONDAL** (`github.com/hackoilll000`) and YouTube channel **TRB FireOps** (`@trbfireops`) with what the app delivers: smooth, continuous hands-free **Flow** across your entire Android phone — from custom voice wake cues (`fire`, `ops`, `trb`, `teddy`) and our sculpted 3D AI cursor to website typing, live voice-to-note dictation, research, image downloads, camera capture, and canvas drawing.

---

## Download the APK

> **Notice:** The compiled APK is generated directly inside the project's file explorer (`app/build/outputs/apk/debug/app-debug.apk`).

### How to Download the APK
1. Open the project workspace.
2. Navigate to the **Project File Explorer**.
3. Open `app/build/outputs/apk/debug/app-debug.apk`.
4. Click the **Raw View** option.
5. The APK download will start automatically on your device.

- **App Name:** `TRB Flow`
- **Build Variant:** `debug`
- **Package ID:** `io.github.hackoilll000.trbflow`
- **Current Version:** `1.0` (`versionCode = 1`)
- **Minimum Android:** Android 7.0 (API 24)
- **Target / Compile SDK:** API 37

---

## Implemented Features

### Custom Multi-Wake-Word Offline Voice Engine
- **Default Wake Words Included:** `fire`, `ops`, `trb`, `teddy` (plus `hey/ok/hi <word>` variants and brand cue `trb flow`).
- **Fully Customizable:** Add your own wake words, remove unwanted cues, or reset to defaults directly inside the Offline Voice Control card (persisted in DataStore).
- **Offline Background STT:** One-click download for compact Alpha Cephei Vosk voice packs (Indian English, Hindi, US English) running continuously in a foreground service.
- **Quick Settings Tile:** Toggle offline voice + cursor control directly from Android Quick Settings (**TRB Flow Voice**) without opening the app.

### Smart Mobile Tasks, Web Typing, Research, Camera, Drawing & Voice Notes
- **Scoped-Storage File & Note Creation:** Ask TRB Flow to *"create a file in mobile"*, *"make a note about workout plan"*, or *"make a document called shopping.txt with milk and eggs"* — saves safely to `Documents/TRB Flow/` with zero broad storage permissions required.
- **Web Typing, Research & Image Downloads:** Open websites, type into web inputs, research topics via Wikipedia/DuckDuckGo saved to `Documents/TRB Flow/`, and download or save images into `Pictures/TRB Flow/`.
- **Camera, Recording, Drawing & Live Voice Notes:** Trigger camera capture or media recording, sketch/draw directly on open drawing apps or export high-resolution Canvas artwork to `Pictures/TRB Flow/`, and dictate live voice into notes.
- **In-App Smart Search & Gallery Find:** Ask *"open gallery and find an image about a dog"* — TRB Flow launches Gallery/Photos visually with the 3D cursor, detects the Search icon/tab when no text bar is visible yet, glides & taps it, types `"dog"`, and submits Search.
- **Chained Natural Execution:** Supports English, Hindi, and Hinglish multi-step commands routed through `SafetyGate`.

### On-Device Offline AI & Turbo Parallel Downloader
- **Real Local LLM Inference:** Download single-file quantized `.gguf` models directly from Hugging Face Hub and run them natively on-device via `io.github.ljcamargo:llamacpp-kotlin`.
- **8x Parallel HTTP Range Turbo Downloader:** Up to 8 concurrent Range streams for large GGUF models (4x for voice packs), HTTP/2 + HTTP/1.1 connection pooling, 256 KB buffers, per-chunk crash-safe resume, live `MB/s` + ETA display, and zero-copy `FileChannel` merge.

### Original 3D AI Cursor & Universal Repository APK Scanner
- **Sculpted 3D Beveled Arrow Cursor:** Dual bevel lighting planes, underside extrusion, dynamic elevation shadow, press-down spring scaling, double concentric tap ripples, target lock brackets, and dual-layer glow trail (`Aurora 3D`, `Obsidian Chrome`, `Nova Reticle`).
- **Universal Repository APK Scanner:** Scan **GitHub**, **GitLab**, and **Codeberg** repositories across official Releases and full recursive file trees.
- **Beta Disclaimer, Remote Policy & APK Integrity Protection:** First-launch beta disclaimer, optional HTTPS policy/GitHub update gate, `AppIntegrityGuard` SHA-256 certificate verification, and `Eco / Balanced / Performance` hardware profiles.

---

## System Requirements

| Requirement | Minimum | Recommended |
| --- | --- | --- |
| Android Version | **Android 7.0 (API 24)** | Android 12–16 (API 31–36+) |
| RAM | 3 GB (`Eco / Low-End` tier) | 6 GB+ |
| Storage | 500 MB free (plus AI model size) | 2 GB+ free |
| CPU Architecture | `arm64-v8a`, `armeabi-v7a`, `x86_64` | `arm64-v8a` |

---

## Building From Source

```bash
# Run unit tests (Robolectric + JVM)
./gradlew :app:testDebugUnitTest --no-daemon

# Build debug APK
./gradlew :app:assembleDebug --no-daemon
# Output: app/build/outputs/apk/debug/app-debug.apk
```

---

## Distribution & Documentation
- [Platform Compatibility Matrix](COMPATIBILITY_MATRIX.md)
- [Security Policy](SECURITY.md)
- [Contributing Guidelines](CONTRIBUTING.md)
- [Changelog](CHANGELOG.md)
- [Code of Conduct](CODE_OF_CONDUCT.md)
- [Remote Policy Example JSON](remote_config.example.json)

---

## Developer & Support

- **Developer:** **AYUSH MONDAL**
- **GitHub:** [@hackoilll000](https://github.com/hackoilll000)
- **YouTube:** [@trbfireops — Subscribe](https://youtube.com/@trbfireops?sub_confirmation=1)

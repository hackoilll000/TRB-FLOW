<div align="center">
  <img src="docs/assets/trb_flow_icon_round.png" alt="TRB Flow Official App Icon — Offline AI Android Assistant by Ayush Mondal TRB FireOps" width="112" height="112" />
  <h1>TRB Flow — Offline AI Android Assistant, Local GGUF LLM, Voice Control & 3D AI Cursor</h1>
  <p>
    <strong>Private, zero-API-key <em>Offline AI for Android</em> by <a href="https://github.com/hackoilll000">Ayush Mondal</a> (<a href="https://youtube.com/@trbfireops?sub_confirmation=1">@trbfireops</a>) — built for the TRB FireOps &amp; SkyDrive open-source ecosystem.</strong>
  </p>
  <p>
    Run on-device <strong>GGUF AI models</strong> (<code>llamacpp-kotlin</code>), hands-free <strong>Offline Vosk Voice Commands</strong> (English, Hindi &amp; Hinglish), a sculpted <strong>3D AI Screen Cursor</strong>, <strong>ZArchiver Auto-Coder</strong>, smart <strong>YouTube / Chrome / Research multitasking</strong>, and a <strong>Universal APK Repo Scanner</strong> — inside a slim <strong>18 MB Release APK</strong> compatible with <strong>Android 7.0 (API 24) to Android 16+ (API 37)</strong>.
  </p>

  <p>
    <a href="apk%20releases/TRB-Flow-v1.0.apk">
      <img src="https://img.shields.io/badge/Download%20Release%20APK-v1.0%20(18%20MB)-00E5D1?style=for-the-badge&logo=android&logoColor=0B111A" alt="Download TRB Flow v1.0 Release APK (18 MB)" />
    </a>
    <a href="apk%20releases/TRB-Flow-v1.0-release.zip">
      <img src="https://img.shields.io/badge/Download%20ZIP-17%20MB-131C2B?style=for-the-badge&logo=files&logoColor=00E5D1" alt="Download TRB Flow v1.0 Compressed ZIP" />
    </a>
    <a href="https://youtube.com/@trbfireops?sub_confirmation=1">
      <img src="https://img.shields.io/badge/YouTube-Subscribe%20%40trbfireops-FF0000?style=for-the-badge&logo=youtube&logoColor=white" alt="Subscribe to TRB FireOps on YouTube" />
    </a>
    <a href="https://github.com/hackoilll000">
      <img src="https://img.shields.io/badge/GitHub-hackoilll000-181717?style=for-the-badge&logo=github&logoColor=white" alt="Ayush Mondal on GitHub" />
    </a>
  </p>
  <p>
    <img src="https://img.shields.io/badge/Offline%20AI-GGUF%20%2B%20Vosk-7F52FF?style=flat-square" alt="Offline AI GGUF and Vosk" />
    <img src="https://img.shields.io/badge/Android-7.0%20to%2016%2B%20(API%2024--37)-3DDC84?style=flat-square" alt="Android 7 to 16+" />
    <img src="https://img.shields.io/badge/Tech-Kotlin%20%7C%20Jetpack%20Compose-00E5D1?style=flat-square" alt="Kotlin Jetpack Compose" />
    <img src="https://img.shields.io/badge/SkyDrive%20%26%20TRB%20Ecosystem-Verified%20Safe-10B981?style=flat-square" alt="SkyDrive and TRB FireOps Ecosystem" />
  </p>
</div>

<p align="center">
  <img src="docs/assets/trb_flow_social_preview.jpg" alt="TRB Flow Offline AI for Android Banner — Local GGUF, Offline Voice, 3D Cursor, ZArchiver Auto-Coder" width="100%" />
</p>

---

## Table of Contents

- [Where & How to Download the APK (Direct & Safe)](#where--how-to-download-the-apk-direct--safe)
- [Internal UI Screenshots — Inside TRB Flow](#internal-ui-screenshots--inside-trb-flow)
- [How TRB Flow Works (Core AI & Automation Engine)](#how-trb-flow-works-core-ai--automation-engine)
- [No-Accessibility Mode & Android 13+ Guided Setup](#no-accessibility-mode--android-13-guided-setup)
- [About the Creator & Channel — Ayush Mondal (@trbfireops) & SkyDrive](#about-the-creator--channel--ayush-mondal-trbfireops--skydrive)
- [System Requirements & Compatibility](#system-requirements--compatibility)
- [Building From Source](#building-from-source)
- [GitHub Search Keywords & Ecosystem Tags](#github-search-keywords--ecosystem-tags)

---

## Where & How to Download the APK (Direct & Safe)

TRB Flow keeps the base APK lightweight (**18 MB**, R8-optimized without damaging runtime libraries) by storing heavy AI brains and speech packs as **optional in-app downloads**.

| Download Option | File Location in Repo | Size | Best For |
| :--- | :--- | :--- | :--- |
| **Signed Release APK** *(Recommended)* | [`apk releases/TRB-Flow-v1.0.apk`](apk%20releases/TRB-Flow-v1.0.apk) | **18 MB** | Direct Android phone install (under GitHub's 25 MB mobile limit) |
| **Compressed Release ZIP** | [`apk releases/TRB-Flow-v1.0-release.zip`](apk%20releases/TRB-Flow-v1.0-release.zip) | **17 MB** | Bundled APK + Release README archive |
| **Release Notes & Hashes** | [`apk releases/README.md`](apk%20releases/README.md) | 2 KB | SHA-256 checksum & install guide |

### Step-by-Step Mobile & PC Download Guide
1. Click [`apk releases/TRB-Flow-v1.0.apk`](apk%20releases/TRB-Flow-v1.0.apk) above (or open the **`apk releases`** folder in this repository).
2. Tap **View raw** (or the **Download** icon at the top-right on GitHub).
3. Once downloaded, open **`TRB-Flow-v1.0.apk`** from your browser downloads or **ZArchiver / Files**.
4. *(Important if upgrading)*: If you previously installed an older *debug* build of `io.github.hackoilll000.trbflow`, uninstall that debug app first before installing the signed Release APK.
5. Open **TRB Flow** → tap **Offline Resource Packs** on the home screen (or the **Models** tab) to download:
   - **Vosk Offline Voice Pack (`36 MB`)** — works without internet in English, Hindi & Hinglish.
   - **SmolLM2 135M Instruct GGUF (`105 MB`)** or **Qwen 2.5 0.5B (`469 MB`)** — on-device offline AI brain.

- **Package / App ID:** `io.github.hackoilll000.trbflow`
- **Version:** `1.0` (`versionCode = 1`)
- **Supported Android:** **Android 7.0 (API 24)** through **Android 16/17 (API 37)**
- **Release APK SHA-256:** `a23ce6656a16def1e91acde165756712418de1724808f9d0eebc6b6765ea4e61`

---

## Internal UI Screenshots — Inside TRB Flow

<p align="center">
  <strong>Precision Obsidian Theme (<code>#0B111A</code> + <code>#131C2B</code> + <code>#00E5D1</code>) • 5 Clean Tabs: Assistant • Live • Models • Access • More</strong>
</p>

<table>
  <tr>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/01_assistant_console.jpg" alt="TRB Flow Assistant Console Screen — Offline Voice, Quick Packs and Command Input" width="220" /><br/>
      <strong>1. Assistant Console</strong><br/>
      <sub>Voice mic, 1-tap Offline Voice/AI packs, quick actions &amp; command feed</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/02_3d_cursor_live.jpg" alt="TRB Flow Live 3D Cursor Stage — Sculpted Beveled Cursor and Multitasking Timeline" width="220" /><br/>
      <strong>2. Live 3D Cursor Stage</strong><br/>
      <sub>Interactive 3D cyan cursor stage, tap ripples &amp; live step timeline</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/03_offline_ai_voice_hub.jpg" alt="TRB Flow Offline AI and Voice Hub — Local GGUF Models and Vosk Voice Packs" width="220" /><br/>
      <strong>3. Offline AI &amp; Voice Hub</strong><br/>
      <sub>Hugging Face GGUF hub, Range downloader &amp; Vosk speech packs</sub>
    </td>
    <td align="center" width="25%">
      <img src="docs/assets/screenshots/04_permissions_setup.jpg" alt="TRB Flow 1-Tap Permissions and Android 13+ Restricted Settings Guide" width="220" /><br/>
      <strong>4. 1-Tap Access Setup</strong><br/>
      <sub>Batch runtime permissions &amp; Android 13+ Hinglish setup guide</sub>
    </td>
  </tr>
</table>

<p align="center">
  <img src="docs/assets/trb_flow_icon.png" alt="TRB Flow Adaptive Launcher Icon" width="64" />
  <img src="docs/assets/trb_flow_icon_round.png" alt="TRB Flow Round Launcher Icon" width="64" />
  <br/>
  <sub>Official TRB Flow Adaptive &amp; Round Launcher Icons (bundled in <code>docs/assets/</code> and <code>app/src/main/res/mipmap-*/</code>)</sub>
</p>

---

## How TRB Flow Works (Core AI & Automation Engine)

TRB Flow combines an **instant offline natural-language router** with an optional **on-device GGUF LLM runtime** (`llamacpp-kotlin`) and **offline Vosk speech recognition**, so commands always execute reliably instead of stopping at speech-to-text transcripts:

| Capability | Example Voice / Text Command | How It Works Inside TRB Flow |
| :--- | :--- | :--- |
| **3D Screen Cursor Sweep** | `"move cursor"` or `"cursor test"` | Smoothly glides the sculpted 3D beveled arrow cursor (`Aurora 3D`, `Obsidian Chrome`, `Nova Reticle`) across screen targets with tap ripples |
| **ZArchiver & File Coder** | `"ZArchiver me Python calculator code likh"` | Generates real Python/Kotlin/HTML/JS files, saves to `Documents/TRB Flow/`, copies code to **Clipboard**, and launches/types inside ZArchiver |
| **Smart File Creation** | `"create file plan.txt with launch checklist"` | Writes real scoped-storage files cleanly via MediaStore / `FileProvider` across Android 7–16+ |
| **System Settings Launcher** | `"open settings"`, `"open wifi settings"` | Opens exact Android system Settings (`Settings.ACTION_SETTINGS`, Wi-Fi, Bluetooth, Accessibility, App Info) |
| **YouTube & Chrome Search** | `"open youtube and search lofi"`, `"open chrome and search android 15"` | Opens YouTube / Chrome directly onto live search results |
| **Offline & Online Research** | `"research Kotlin Coroutines"` | Queries summaries & saves clean `.md` research notes in `Documents/TRB Flow/` with instant web fallback |
| **True Multitasking** | `"open settings and open chrome then create file multi.txt with test"` | Splits compound instructions into ordered sequential steps with live status tracking & SafetyGate checks |
| **Custom Wake Words** | `"fire"`, `"ops"`, `"trb"`, `"teddy"` | Always-on foreground offline voice control + Quick Settings Tile (**TRB Flow Voice**) |
| **Universal APK Scanner** | Scan GitHub / GitLab / Codeberg | Discovers release APKs & source trees cleanly inside the **More** tab |
| **Remote & Multi-Provider** | Local GGUF, OpenAI, Anthropic, OpenRouter, Ollama, LM Studio, vLLM | Hardware-tiered runtime (`Eco`, `Balanced`, `Performance`) with KeyStore-encrypted API vault |

---

## No-Accessibility Mode & Android 13+ Guided Setup

Google / Android 13+ enforces **Enhanced Confirmation Mode (Restricted Settings)** on sideloaded APKs when enabling Accessibility or Overlay permissions. TRB Flow handles this cleanly and transparently:

1. **Works Even Without Accessibility (Standard Mode):** Voice Commands, System Settings, Chrome, YouTube, Google Search, Markdown Research, Document Creation, Offline GGUF Chat, and ZArchiver / File Explorer saving **with instant Clipboard auto-copy** work immediately without Accessibility.
2. **10-Second Guided Unlock (When Full Screen-Tapping Is Desired):**
   - Open the **Access** tab → tap **Auto-Start All Permissions Setup** to grant Microphone & Notifications in 1 tap.
   - If Android displays *"App was denied access"* on Accessibility: tap **Open App Info** inside TRB Flow's guided sheet → tap the top-right **⋮ (3-dot menu)** *(or scroll to the bottom on Xiaomi/Redmi/Realme/Vivo)* → **Allow restricted settings** → verify PIN/Fingerprint → turn **TRB Flow Interaction Engine** ON.

---

## About the Creator & Channel — Ayush Mondal (@trbfireops) & SkyDrive

**TRB Flow** is designed and engineered by **Ayush Mondal** ([`@hackoilll000`](https://github.com/hackoilll000) • [ayushmondal.cyou](https://ayushmondal.cyou)), an independent Android, AI tooling, and privacy-first software developer and the creator behind the YouTube tech channel **TRB FireOps (`@trbfireops`)**.

### Related Ecosystem Projects (TRB FireOps • SkyDrive • Offline AI)
- **YouTube — TRB FireOps (`@trbfireops`):** Walkthroughs, open-source Android app releases, offline AI tutorials, cloud storage tools, and mobile automation demos → [**Subscribe to @trbfireops**](https://youtube.com/@trbfireops?sub_confirmation=1)
- **TRB Flow (This Repository):** Offline AI Mobile Assistant, Local GGUF Runner, Offline Vosk Voice Engine & 3D AI Cursor for Android.
- **SkyDrive / AetherVault & Ayush-Khoj-Browser:** Companion cloud-storage utility & privacy-focused Android browser projects built under the same **@trbfireops / @hackoilll000** open-source ecosystem ([View all projects on GitHub](https://github.com/hackoilll000)).

---

## System Requirements & Compatibility

| Specification | Minimum | Recommended |
| :--- | :--- | :--- |
| **Android OS** | **Android 7.0 (API 24)** | Android 12 – Android 16+ (API 31–37) |
| **RAM** | 3 GB (`Eco` tier + `SmolLM2 135M`) | 6 GB+ (`Balanced` / `Performance` + `Qwen 2.5 0.5B` / `1.5B`) |
| **Base App Size** | **18 MB** Release APK | +36 MB Vosk Voice Pack + 105 MB SmolLM2 GGUF |
| **CPU ABIs** | `arm64-v8a`, `x86_64` | `arm64-v8a` |

---

## Building From Source

```bash
# Run full JVM + Robolectric workflow test suite (25+ tests)
./gradlew :app:testDebugUnitTest --no-daemon

# Run Android Lint verification
./gradlew :app:lintDebug --no-daemon

# Build R8-minified Release APK (provide keystore env vars)
./gradlew :app:assembleRelease --no-daemon
# Output: app/build/outputs/apk/release/app-release.apk
```

### Documentation & Policies
- [Platform Compatibility Matrix](COMPATIBILITY_MATRIX.md)
- [Android Architecture](docs/ANDROID_ARCHITECTURE.md)
- [Permissions & Privacy](docs/PERMISSIONS_AND_PRIVACY.md)
- [GitHub Repository SEO Guide & Topics](.github/REPO_SEO_GUIDE.md)
- [Security Policy](SECURITY.md) • [Changelog](CHANGELOG.md) • [Contributing](CONTRIBUTING.md)

---

## GitHub Search Keywords & Ecosystem Tags

> **Topics for GitHub Indexing:** `offline-ai` • `android-ai` • `local-llm` • `gguf` • `llama-cpp` • `vosk-speech-recognition` • `ai-assistant` • `skydrive` • `trb-flow` • `trb-fireops` • `ayush-mondal` • `voice-control` • `3d-cursor` • `zarchiver` • `jetpack-compose` • `kotlin` • `on-device-ai` • `privacy-first` • `android-automation` • `open-source-android`

<div align="center">
  Made with care by <strong>Ayush Mondal (<a href="https://youtube.com/@trbfireops?sub_confirmation=1">@trbfireops</a>)</strong> • GitHub: <a href="https://github.com/hackoilll000">@hackoilll000</a>
</div>

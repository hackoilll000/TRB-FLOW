# TRB Flow — Showcase, Thumbnails & Explainer Video Kit

Created by **AYUSH MONDAL** (`@trbfireops`)

---

## Asset Inventory

### 1. APK Build (Project Explorer)
- `releases/TRB-Flow-v1.0.apk` — Compiled Android APK ready to install on Android devices (`minSdk 24` / Android 7.0 through Android 16+).

### 2. Animated Explainer & Tutorial Video (`marketing/TRB-Flow-Explainer-Video.mp4`)
- **Specs**: `1920x1080` @ 30 fps (`H.264` + 44.1 kHz stereo `AAC`), `37.50 seconds`, smooth zoom/pan camera motion, animated 3D cyan cursor gliding across tutorial cards, cyan timeline progress bar, synthesized ambient studio music pad, transition chimes, and tactile click SFX.
- **Note**: Because this build environment has no live Android emulator or screen-capture device attached, `TRB-Flow-Explainer-Video.mp4` is a studio-rendered motion graphics explainer rather than a raw phone screen recording. You can optionally drop short live screen clips recorded on your own phone over sections `0:14`–`0:32` in any video editor.

---

## Video Chapter Breakdown (`TRB-Flow-Explainer-Video.mp4`)

- `0:00 – 0:04` **The Hook**: Rebuilding `$100/mo` cloud desktop/browser AI agents natively on Android for `$0` and 100% offline.
- `0:04 – 0:09` **Where the Idea Came From & What It Replaces**: Paid cloud VMs vs TRB Flow running directly on your phone in Airplane Mode with zero screen uploads.
- `0:09 – 0:14` **How It Works Under the Hood**:
  1. **Local GGUF Brain (`llama.cpp`)** — zero-copy `mmap` inference (Qwen 2.5, SmolLM2, Llama 3).
  2. **Offline Vosk Voice** — continuous wake-word detection (`fire`, `ops`, `trb`, `teddy`, or custom).
  3. **Live 3D Cursor Engine** — Android Accessibility node-tree inspection + visual cursor + touch gestures.
- `0:14 – 0:19` **Tutorial Step 1 (Models & Customization)**: Downloading a GGUF model + ~40 MB Vosk pack with the multi-stream downloader and picking a 3D cursor skin.
- `0:19 – 0:24` **Tutorial Step 2 (Persistent Permissions & Wake Words)**: Enabling Accessibility, Floating Overlay Pill, Mic/Screen access, and typo-tolerant matching (`Chorme` -> `Chrome`, `Galery` -> `Gallery`).
- `0:24 – 0:29` **Full Mobile Control**: Typing on websites, composing notes via live voice dictation, camera photos, audio recording, image downloads, research, and file creation.
- `0:29 – 0:34` **Multi-Step Execution & Auto Updates**: Chaining commands inside apps + automatic GitHub Releases update pop-out + `SafetyGate` privacy & R8/anti-tamper protection.
- `0:34 – 0:37` **Default Cursor Self-Test**: Running the built-in self-test that visually launches YouTube, searches `@trbfireops`, and hits Subscribe.

---

## Ready-to-Paste YouTube Title & Description

**Title:**
`I Rebuilt Paid Cloud AI Agents on a Phone (100% Offline & Open Source) | TRB Flow`

**Description:**
```text
I built TRB Flow — a 100% offline, open-source Android AI agent and 3D voice cursor that replaces expensive $20–$200/month cloud computer-use subscriptions and runs completely locally on your phone (even in Airplane Mode).

What TRB Flow Does:
• Runs local GGUF models (Qwen 2.5, SmolLM2, Llama 3) via llama.cpp right on Android
• Hands-free offline wake words ("fire", "ops", "trb", "teddy" or custom via Vosk)
• Live 3D floating cursor that visually opens apps, navigates menus, types, and taps
• Multi-step task chaining ("Open gallery and find an image of a dog", type on websites, take notes, capture photos, download images, record audio)
• Typo-tolerant app matching & automatic GitHub release update pop-out
• Strict SafetyGate protection (never reads passwords/banking or alters system settings)

Chapters:
0:00 Rebuilding $100/mo Cloud Agents Offline ($0)
0:04 Where the Idea Came From & What It Replaces
0:09 How TRB Flow Works (GGUF + Vosk + 3D Cursor)
0:14 Step 1: Download Offline AI Model & Voice Pack
0:19 Step 2: Permissions & Custom Wake Words
0:24 Full Mobile Automation Features
0:29 Multi-Step Tasks & Auto Update Pop-Out
0:34 Live Cursor Self-Test (@trbfireops)

Subscribe for more open-source mobile AI builds: https://www.youtube.com/@trbfireops
```

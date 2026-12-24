# TRB Flow Release APK & Compressed ZIP

- **Release APK:** `TRB-Flow-v1.0.apk` (~18 MB, R8-minified & resource-shrunk, GitHub <25 MB upload ready)
- **Compressed ZIP:** `TRB-Flow-v1.0-release.zip`
- **Package / App ID:** `io.github.hackoilll000.trbflow`
- **Version:** `1.0` (`versionCode = 1`)
- **APK SHA-256:** `f07c910d7be4a5baaa46a91dfdee9fcf4daa94cee3ecab6133b300de6384f18f`

## What's Fixed & Restored in This Release Build
- **Classic Precision Obsidian UI Preserved:** Classic `#0B111A` / `#131C2B` surfaces with `#00E5D1` cyan accent, clean 5-tab navigation (`Assistant`, `Live`, `Models`, `Access`, `More`), plus a compact **Offline Resource Packs** banner on the home screen to download on-device Voice (`36 MB`) and AI (`SmolLM2 135M — 105 MB`) packs inside the app without bloating the base APK.
- **Offline GGUF AI Fixed:** Fixed `LlamaHelper` `ContentResolver` loading with `file://` URIs (`LocalGgufRuntime`), fixed `streamGenerate` 90-second generation hang, fixed Hugging Face CDN range probing & HTTP 416 cleanup (`ParallelRangeDownloader`), and added verified 105 MB `SmolLM2 135M Instruct`.
- **All Core Workflows Verified:**
  - Smooth 3D screen cursor sweep & click pulse (`move cursor`)
  - Universal Android Settings intents (`open settings`, `open wifi settings`)
  - Real file creation & ZArchiver / File Explorer live code writing (`create file`, `ZArchiver me python code likh`)
  - YouTube & Chrome launching + direct search (`open youtube and search ...`, `open chrome and search ...`)
  - Offline/Online Markdown Research (`research ...`)
  - Sequential Multitasking (`open settings and open chrome then create file ...`)
  - Zero black-screen startup flash (`windowBackground` + root `Surface`) and Android 13+ Restricted Settings onboarding (`PermissionSetupSheet`).

## Installing & Uploading on Mobile
- **GitHub Mobile / Web Upload:** Because `TRB-Flow-v1.0.apk` is compressed to **18 MB** (under GitHub's 25 MB limit) and `TRB-Flow-v1.0-release.zip` is also included, you can upload either file directly to GitHub Releases or your repo from mobile.
- **Clean Install Note:** If you previously installed a *debug* build of `io.github.hackoilll000.trbflow`, uninstall the old debug app first before installing this signed release APK (`"App not installed"` otherwise occurs due to debug vs release signature mismatch).

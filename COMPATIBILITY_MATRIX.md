# Universal Open-Source Android Distribution Compatibility Matrix

This audit reflects the **actual current technical state** of TRB Flow (`io.github.hackoilll000.trbflow`, `minSdk = 24`, `targetSdk = 37`, `v1.0.0`, `versionCode = 1`). No fake approvals or invented scores are reported.

| Platform | Source Compatibility | Binary Format | Update Support | Current Status / Blockers |
| --- | --- | --- | --- | --- |
| **GitHub Releases** | Full Kotlin source in repo | Signed R8 Release APK (`apk releases/TRB-Flow-v1.0.apk`, 18 MB) | Supported via GitHub Releases API & `GitHubUpdateChecker` (`hackoilll000/TRB-FLOW`) | Ready — attach `TRB-Flow-v1.0.apk` to tagged release `v1.0.0` at `releases/latest`. |
| **Orion Store** | Public GitHub repo URL | Release APK asset | Automatic version & release tracking | Ready — search **"TRB Flow"** in Orion Store for 1-tap install & updates. |
| **Obtainium** | Public GitHub repo URL | Release APK asset | Automatic tag/asset tracking | Ready as soon as versioned GitHub Releases (`v1.0.0`, `v1.1.0`, ...) attach an APK asset. |
| **IzzyOnDroid** | Public GitHub repo | Developer-signed Release APK | Repository-managed | Requires public tagged GitHub Release with reproducible/signed release APK, clean Fastlane metadata (present in `fastlane/metadata/android/en-US/`), and inclusion-policy review of optional Google Services plugin & binary `.aar` deps (`llamacpp-kotlin`, `vosk-android`). |
| **F-Droid (Main Repo)** | Full source build required | Built & signed by F-Droid | Repository-managed | Root MIT `LICENSE` added. Remaining F-Droid inclusion blockers: uses `com.google.gms.google-services` plugin and prebuilt native `.aar` dependencies (`io.github.ljcamargo:llamacpp-kotlin`, `com.alphacephei:vosk-android`), which require building from source cleanly under F-Droid's FOSS recipe rules. |
| **Direct APK (File Explorer)** | N/A | `apk releases/TRB-Flow-v1.0.apk` / `app/build/outputs/apk/debug/app-debug.apk` | Manual or via `RemoteControlManager` / `GitHubUpdateChecker` | Working right now (built & verified in this workspace). |

## Official Guidelines Referenced
- **F-Droid:** https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/
- **IzzyOnDroid:** https://izzyondroid.org/docs/general/AppInclusionPolicy/

## Fastlane Metadata Included
- `fastlane/metadata/android/en-US/short_description.txt`
- `fastlane/metadata/android/en-US/full_description.txt`
- `fastlane/metadata/android/en-US/changelogs/1.txt`

## Pre-Release Checklist Before Submitting to Public Repositories
- [x] **1. Add a root `LICENSE` file** — MIT License added at repo root (`Copyright (c) 2026 Ayush Mondal (hackoilll000)`).
- [ ] **2. Back up your private release keystore** securely outside the repository before publishing permanent production releases.
- [ ] **3. Pin release cert fingerprint** — Copy your release certificate SHA-256 fingerprint from **About & Credits → APK Integrity Protection** and set `AppIntegrityGuard.PINNED_RELEASE_CERT_SHA256`.
- [ ] **4. Mirror Fastlane visual assets** under `fastlane/metadata/android/en-US/images/phoneScreenshots/` and `icon.png` (current verified screenshots & icons are in `docs/assets/`).
- [ ] **5. Publish tagged GitHub Release `v1.0.0`** at `https://github.com/hackoilll000/TRB-FLOW/releases` with `TRB-Flow-v1.0.apk` and SHA-256 checksums.

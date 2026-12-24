# Universal Open-Source Android Distribution Compatibility Matrix

This audit reflects the **actual current technical state** of TRB Flow (`io.github.hackoilll000.trbflow`, `minSdk = 24`, `targetSdk = 37`). No fake approvals or invented scores are reported.

| Platform | Source Compatibility | Binary Format | Update Support | Current Status / Blockers |
| --- | --- | --- | --- | --- |
| **GitHub Releases** | Full source in repo | Developer-signed Universal APK (`debug` currently generated locally) | Supported via GitHub Releases API & `GitHubUpdateChecker` | Ready once a release keystore is configured and tagged release APK is uploaded. |
| **Obtainium** | Public GitHub repo URL | Release APK asset | Automatic tag/asset tracking | Ready as soon as versioned GitHub Releases (`v1.0`, `v1.1`, ...) attach an APK asset. |
| **IzzyOnDroid** | Public GitHub repo | Developer-signed Release APK | Repository-managed | Requires public tagged GitHub Release with reproducible/signed release APK, clean Fastlane metadata (added in `fastlane/metadata/android/en-US/`), and inclusion-policy review of optional Google Services plugin & binary `.aar` deps (`llamacpp-kotlin`, `vosk-android`). |
| **F-Droid (Main Repo)** | Full source build required | Built & signed by F-Droid | Repository-managed | **Audit blocker:** Uses `com.google.gms.google-services` plugin and prebuilt native `.aar` dependencies (`io.github.ljcamargo:llamacpp-kotlin`, `com.alphacephei:vosk-android`). Also requires an OSI-approved license file (`LICENSE`) in the repo root and building completely from source without proprietary binaries. |
| **Direct APK (File Explorer)** | N/A | `app/build/outputs/apk/debug/app-debug.apk` | Manual or via `RemoteControlManager` / `GitHubUpdateChecker` | Working right now (built & verified in this workspace). |

## Official Guidelines Referenced
- **F-Droid:** https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/
- **IzzyOnDroid:** https://izzyondroid.org/docs/general/AppInclusionPolicy/

## Fastlane Metadata Included
- `fastlane/metadata/android/en-US/short_description.txt`
- `fastlane/metadata/android/en-US/full_description.txt`
- `fastlane/metadata/android/en-US/changelogs/1.txt`

## Pre-Release Checklist Before Submitting to Public Repositories
1. Add a root `LICENSE` file matching your chosen open-source license.
2. Create and securely back up your private **release keystore** outside the repository.
3. Copy your release certificate SHA-256 fingerprint from **About & Credits → APK Integrity Protection** and set `AppIntegrityGuard.PINNED_RELEASE_CERT_SHA256`.
4. Add phone screenshots under `fastlane/metadata/android/en-US/images/phoneScreenshots/` and launcher icon under `fastlane/metadata/android/en-US/images/icon.png`.
5. Publish a signed GitHub Release tag (e.g. `v1.0.0`) with SHA-256 checksums.

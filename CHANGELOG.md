# Changelog

All notable changes to **TRB Flow** for Android are documented here.

## [1.0.0-beta] — 2026-12-23
### Added
- Rebranded to **TRB Flow** (created by **AYUSH MONDAL** / **TRB FireOps** / `github.com/hackoilll000`).
- Customizable multiple wake words (`fire`, `ops`, `trb`, `teddy` by default, add/remove/reset in UI).
- Scoped-storage mobile file, document, and note creation (`Documents/TRB Flow/` with zero storage permissions).
- Smart in-app & Gallery visual search (`performInAppFind` taps Search icon when no search box is open yet, types clean subject, and submits).
- On-device offline AI inference via `llamacpp-kotlin` with Hugging Face GGUF discovery and one-click download/load.
- Offline background voice-to-text control powered by Alpha Cephei Vosk (`en_in`, `hi_in`, `en_us` packs) with Quick Settings tile (**TRB Flow Voice**).
- Original sculpted **3D AI Arrow Cursor** (`Aurora 3D`, `Obsidian Chrome`, `Nova Reticle`) with dual bevel shading, underside extrusion, dynamic elevation shadow, press-down scale, double tap ripples, and dual-layer trail.
- Visual home-screen app search & click launch via Accessibility Service (with App Drawer scrolling).
- Multi-connection **8x parallel HTTP Range turbo downloader** (HTTP/2 + HTTP/1.1 pooling, 256 KB buffers, per-chunk resume, live `MB/s` + ETA, zero-copy merge).
- First-launch **Beta Testing Disclaimer & Terms** gate.
- Remote policy & update gate (`RemoteControlManager`, `remote_config.example.json`) + direct **GitHub Update Detector**.
- **Universal Repository APK Scanner** supporting GitHub, GitLab, and Codeberg (Releases + recursive repository trees).
- **APK Integrity Protection** (`AppIntegrityGuard` SHA-256 signing certificate verifier).
- **Adaptive Device Performance Profile** (`Eco / Low-End`, `Balanced`, `Performance / High-End`).
- **About & Credits** screen with developer credit (`AYUSH MONDAL`) and red YouTube Subscribe button (`@trbfireops`).

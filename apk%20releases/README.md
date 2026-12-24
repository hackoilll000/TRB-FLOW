# TRB Flow APK Releases

- **APK File**: `TRB-Flow-v1.0.apk` (development debug build)
- **Package ID**: `io.github.hackoilll000.trbflow`
- **Version**: `1.0` (`versionCode: 1`)
- **Supported Android**: Android 7.0+ (`minSdk 24` to `targetSdk 37`)
- **Size**: `115 MB`
- **SHA-256**: `d446ced333c0a75f96aeb8b5db1bcb1bd1c7796292d4eb085fbf48ec2cfab886`
- **Signing**: Debug-signed for local testing only because no private release keystore is present in this build environment. For public distribution without Play Protect unknown/debug-signer warnings, generate a single reusable release keystore and build signed release APKs via `.github/workflows/release.yml` (push a `v*` tag with `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD` stored in GitHub Secrets).

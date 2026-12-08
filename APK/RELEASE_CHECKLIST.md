# ILMORA Production APK Release Checklist

Use this repeatable checklist before publishing any new ILMORA Android APK release so customers receive reliable automatic updates without SHA-256 or signing errors.

## 1. Version & Code Preparation
- [ ] Increment `versionCode` (strictly higher integer, e.g., `8` -> `9`) and update `versionName` (e.g., `"1.7.1"`) in `app/build.gradle.kts`.
- [ ] Keep `applicationId = "com.aistudio.ilmora.kxmpzq"` and `signingConfigs` unchanged so existing customer installations upgrade cleanly without uninstalling.
- [ ] If web UI assets changed, keep `web-dist/index.html` synced with `app/src/main/assets/index.html`.
- [ ] Prepend a `## vX.Y.Z (Build N)` entry to `APK/RELEASE_NOTES.md` and update `ILMORA/Release/RELEASE_NOTES.md`.

## 2. Build, Verify & Generate Checksums Together
- [ ] Run unit & Robolectric tests:
  ```bash
  ./gradlew :app:testDebugUnitTest
  ```
- [ ] Build the signed APK (or run GitHub Actions workflow `.github/workflows/ilmora-release.yml`).
- [ ] Synchronize APK binary + SHA-256 + `version.json` + `release.json` + `SHA256SUMS.txt` in one command:
  ```bash
  chmod +x scripts/prepare-release.sh
  ./scripts/prepare-release.sh
  ```
- [ ] Confirm `APK/version.json` and `ILMORA/Release/release.json` both show:
  - Non-empty 64-character lowercase `sha256` & `apkSha256` matching `sha256sum ILMORA/Release/ILMORA_vX.Y.Z.apk`
  - Exact `apkSizeBytes` matching the APK file size
  - Matching `signingSha256` (`53:CB:52:3F:B1:66:E4:3B:4F:21:CA:CB:1F:26:09:A0:11:7F:3A:EA:33:07:6D:78:D8:4D:47:8F:F8:55:FF:83` for existing AI Studio debug-key builds, or your production keystore cert consistently across every release)
  - Exact matching `apkUrl` filename (e.g., `ILMORA_vX.Y.Z.apk`)

## 3. Publish to GitHub Releases (`howiearn53-cyber/ILMORA-Technology`)
- [ ] Commit updated `APK/version.json`, `APK/RELEASE_NOTES.md`, and `ILMORA/Release/*` to `main`.
- [ ] Publish GitHub Release with tag `vX.Y.Z` (not draft, not prerelease) and attach:
  1. `ILMORA_vX.Y.Z.apk` (exact filename referenced by `APK/version.json`)
  2. `APK/version.json` uploaded as `version.json`
  3. `ILMORA/Release/SHA256SUMS.txt` (optional extra checksum file supported automatically by `UpdateManager`)
- [ ] Verify the public asset URL responds HTTP 200/302 over HTTPS.

## 4. Upgrade Verification Test (Older Build -> Newer Build)
- [ ] Install the previous build (`Build N`, e.g., `v1.6.0` Build 7) on a physical device or emulator.
- [ ] Verify automatic check triggers on launch/resume (when cooldown allows) or tap **Menu (`⋮`) -> App Update**.
- [ ] Confirm **Update Available: vX.Y.Z (Build N+1)** displays release notes and SHA-256 preview.
- [ ] Tap **Download & Install Update**, grant Unknown App Sources permission if prompted, verify SHA-256 + package ID + signing match passes cleanly, and confirm Android Package Installer upgrades in place without losing local customer profiles, cart, or orders.

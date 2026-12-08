# ILMORA v1.7.0 (Build 8) Release Notes

- **Navy + Gold Theme, Light/Dark Mode & Typography Controls**: Upgraded the Android Material 3 theme, splash screen (`IlmoraSplashScreen.kt`), and storefront UI to the vibrant Navy (`#0B1F47`) and Gold (`#D97706` / `#F59E0B`) palette with persistent Dark Mode (`ilmora_theme_v1`), Admin-configurable Home Banner (`store.homeBanner`), and font/scale controls (`store.uiPrefs`).
- **Device Optimization Engine (`DeviceOptimizationHelper.kt`)**: Profiles device RAM, low-RAM status, CPU cores, density, and font scale to select `performance`, `balanced`, or `high_quality` (`data-perf`) tiers with user override support.
- **Zero-Auth Customer Profiles & Privacy Protection**: Automatic local household customer profiles (`ILM-10001+`) with local switcher (zero login/password/OTP gates), zero numeric customer stock counts (`Available`, `Limited Stock`, `Out of Stock`), Quick View modal, Search autocomplete, 12-item catalog pagination, Makli FREE delivery (`Rs. 0`), and COD-only checkout.
- **Reliable Automatic App Updates & Verified SHA-256 Metadata**: Enabled default 6-hour `WorkManager` background checks (`autoUpdateEnabled = true`) plus launch, resume, and network-recovery checks, cross-source SHA-256 checksum merging across GitHub Releases / companion `.sha256` / `APK/version.json` / `ILMORA/Release/release.json`, and added memoized `computeReports()`, deterministic `computeSmartBusinessInsights()`, interactive Drill-Down Modal, customizable Smart Report Canvas (`pinnedReports`), and 20-item Admin table pagination while preserving 100% local Android Keystore Admin authentication.

## Artifact Verification
- **APK File**: `ILMORA_v1.7.0.apk`
- **Package ID**: `com.aistudio.ilmora.kxmpzq`
- **Version**: `1.7.0` (`versionCode: 8`)
- **Signing Cert SHA-256**: `53:CB:52:3F:B1:66:E4:3B:4F:21:CA:CB:1F:26:09:A0:11:7F:3A:EA:33:07:6D:78:D8:4D:47:8F:F8:55:FF:83`
- **Release Tag**: `v1.7.0` (exact APK `sha256` and `apkSizeBytes` are verified and synchronized across `APK/version.json`, `ILMORA/Release/release.json`, and `ILMORA/Release/SHA256SUMS.txt` via `scripts/prepare-release.sh` and `.github/workflows/ilmora-release.yml`)

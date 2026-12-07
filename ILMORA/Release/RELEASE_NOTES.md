# ILMORA v1.4.0 (Build 5) Release Notes

- **Redesigned Customer Menu**: Contains strictly 3 customer options (`Smart Shop Assistant`, `Family Shopping List`, `App Update`). Legacy menu entries and screens have been cleanly removed.
- **AI Smart Shop Assistant**: Powered by Firebase AI Logic with Firebase App Check, delivering English and Urdu natural-language product discovery, complementary live-catalog suggestions, unavailable-item handling, real prices/stock, and direct `+ Cart` and `+ List` actions.
- **Family Shopping List Upgrade**: Supports multiple named lists per permanent Customer ID (`ILM-10001+`), inline editing, `Pending`/`Purchased` filters, progress bar, pending/total cost estimates, bulk pending-to-cart add, out-of-stock alerts, and HTTPS cross-device sync.
- **Dedicated App Update Screen**: Focused solely on ILMORA update status, installed vs. latest version details, SHA-256 verification preview, live download percentage bar, cancel/retry controls, unknown-sources permission prompt, and verified `FileProvider` installation via GitHub Releases (`howiearn53-cyber/ilmora-technologies`).
- **Backend-Verified Admin Authentication**: Replaced client-side hardcoded Admin credentials with HTTPS backend `scrypt` authentication, short-lived `Bearer` session tokens in memory, first-run Admin setup, and in-app password rotation.

## Artifact Verification
- **APK File**: `ILMORA.apk`
- **Package ID**: `com.aistudio.ilmora.kxmpzq`
- **Version**: `1.4.0` (`versionCode: 5`)
- **Size**: `22183709` bytes
- **SHA-256**: `0bf2b84cb67b258cfba600ea605e9236ee7215055e129aec9d91ccaa7e79c661`
- **Signing Cert SHA-256**: `53:CB:52:3F:B1:66:E4:3B:4F:21:CA:CB:1F:26:09:A0:11:7F:3A:EA:33:07:6D:78:D8:4D:47:8F:F8:55:FF:83`

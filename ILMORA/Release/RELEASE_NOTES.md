# ILMORA v1.6.0 (Build 7) Release Notes

- **Completely Local Admin Authentication (`LocalAdminAuthManager.kt`)**: Admin authentication runs 100% locally on the device with fixed read-only username `admin` and zero dependency on an external backend, HTTPS URL, Firebase, OTP gateway, or GitHub API.
- **Cryptographically Secure Initial Password Generator (`SecureRandom`)**: Generates a 16-character strong random password (uppercase, lowercase, numbers, and special characters) on first setup, displays it clearly by default with **Copy** (flagged sensitive on Android 13+) and **Show/Hide** controls, and requires explicit confirmation before persisting.
- **Android Keystore + Salted PBKDF2 Storage**: Stores a salted `PBKDF2WithHmacSHA256` (`120,000` iterations) hash encrypted with **Android Keystore AES-256-GCM** inside `MODE_PRIVATE` `SharedPreferences`, persisting safely across app updates without plaintext storage or resets.
- **Optional Password Change & Role Isolation**: Added **Admin Settings → Security → Change Admin Password** (`Current Password`, `New Password`, `Confirm New Password`) with immediate invalidation of the old password and older sessions, strict Admin vs Rider separation, and clear device-local limitation disclosure.

## Artifact Verification
- **APK File**: `ILMORA.apk`
- **Package ID**: `com.aistudio.ilmora.kxmpzq`
- **Version**: `1.6.0` (`versionCode: 7`)
- **Size**: `21977346` bytes
- **SHA-256**: `91e1e1fbea165c8178b4045e1a8ed637be79856151a8b391aefba7ccaa0a2090`
- **Signing Cert SHA-256**: `53:CB:52:3F:B1:66:E4:3B:4F:21:CA:CB:1F:26:09:A0:11:7F:3A:EA:33:07:6D:78:D8:4D:47:8F:F8:55:FF:83`

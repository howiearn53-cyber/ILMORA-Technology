# ILMORA TECHNOLOGIES — Home Delivery & Commerce Platform

Official production platform for **ILMORA** (Makli delivery operations), combining a native **Android Kotlin + Jetpack Compose** host application, a self-contained bilingual **Web Application** (`index.html`), and a **Node.js HTTPS Backend** for Admin authentication, cross-device customer shopping-list sync, GitHub Control Center operations, and APK release publishing.

- **Official Repository**: `https://github.com/howiearn53-cyber/ilmora-technologies`
- **Android Application ID (`packageName`)**: `com.aistudio.ilmora.kxmpzq` (Kotlin namespace: `com.example`)

---

## Version Summary (Web App vs. Android APK)

| Component | Version Identifier | Source of Truth | Notes |
| --- | --- | --- | --- |
| **Web Application** | `1.4.0` | `web-dist/index.html`, `app/src/main/assets/index.html`, `backend/package.json` | Single-file HTML/JS storefront, Rider portal, and Admin Command Center |
| **Android APK (`versionName`)** | `1.4.0` | `app/build.gradle.kts`, `APK/version.json`, `ILMORA/Release/release.json` | Human-readable release version shipped in the Android package |
| **Android APK (`versionCode`)** | `5` | `app/build.gradle.kts` (`versionCode = 5`) | Monotonic integer build number enforced for safe in-app upgrades |

> Always increment `versionCode` in `app/build.gradle.kts` on every Android APK release; Web App UI/assets (`web-dist/index.html`) can be deployed independently or bundled inside the next APK build.

---

## Implemented Architecture & Features

### 1. Customer Application (Android & Web)
- **Catalog & Bilingual Storefront**: Category filtering, product detail pages, Favorites, Public Positive Reviews, Cart, and instant English / Urdu (RTL) switching.
- **Customer Accounts & Order Tracking**: Permanent Customer IDs (`ILM-10001+`), salted SHA-256 client password hashing, optional HTTPS OTP password recovery (`OtpGatewayClient.kt`), Makli Cash-on-Delivery (COD) checkout with mandatory fresh GPS coordinates (`LocationHelper.kt`) and Address Book, 4-stage order progress timeline, and Personal Customer COD & Account Ledger.
- **Redesigned 3-Option Customer Menu (`⋮`)**:
  1. **Smart Shop Assistant**: Powered by Firebase AI Logic (`SmartShopAssistantEngine.kt`, Gemini model) with Firebase App Check (`AppCheckInit.kt`), providing English and Urdu natural-language product search, complementary live-catalog recommendations, real prices/stock status, and direct `+ Cart` and `+ List` actions.
  2. **Family Shopping List**: Customer-isolated multi-list manager with inline item editing, `Pending` / `Purchased` filters, progress indicator, pending and total cost estimates, bulk pending-to-cart add, out-of-stock indicators, and HTTPS cross-device sync (`CustomerListSyncClient.kt` -> `POST /api/customer/shopping-lists/sync`).
  3. **App Update**: Dedicated update screen showing installed vs. latest APK `versionName` and `versionCode`, SHA-256 integrity preview, live download percentage bar, cancel/retry controls, `REQUEST_INSTALL_PACKAGES` permission prompt, and verified `FileProvider` handoff (`UpdateManager.kt`).

### 2. Rider Delivery & Settlement Portal
- Role-gated Staff Sign-In (opened by tapping the ILMORA brand logo 5 times).
- Confirmed / Active / Completed delivery queue filters, route optimization and Google Maps navigation handoff (`openExternalNavigation`), COD collection verification with discrepancy detection, cash/digital settlement submission with Android Photo Picker receipt attachment (`MediaCaptureHelper.kt`), and foreground duty GPS tracking (`RiderTrackingService.kt`).

### 3. Admin Command Center
- **Backend-Verified Admin Authentication**: Admin login verifies over HTTPS against `/api/admin/auth/*` using salted `scrypt` password hashes and short-lived HMAC-SHA256 `Authorization: Bearer` tokens stored strictly in runtime memory (never in `localStorage`, APK assets, or source files).
- **Operational & BI Suites**: Executive / Operations / Analytics workspace modes, Global Search, Notification Center, Order Dispatch, Customer Directory & Feedback moderation, Product/Inventory/Warehouse transfers, Rider Accounts & Live Map, Audit Trail, and JSON Backup & Restore.
- **Financial Ledger & Accounting**: Double-entry Chart of Accounts, 9 operating expense categories, supplier purchases, opening balances, COD discrepancy review, rider cash/digital settlements, daily closing, journal reversals, and 15 CSV-exportable financial reports.
- **Technology Center**: Public GitHub Control Center (`GitHubControlClient.kt`), App Update Management, stable release pinning (`APK/version.json` with `"rollback": true`), and HTTPS backend integration for controlled file commits and APK release publishing.

---

## Security & Credential Policy

1. **No Hardcoded Admin Passwords or Secrets**:
   - No Admin password, `GITHUB_TOKEN`, or `ILMORA_ADMIN_SECRET` is stored in `index.html`, `web-dist/`, Kotlin source files, `strings.xml`, `AndroidManifest.xml`, or repository documentation.
2. **Backend-Only Sensitive Credentials**:
   - `GITHUB_TOKEN` and `ILMORA_ADMIN_SECRET` live strictly in backend environment variables (`.env` on your deployed server or cloud Secret Manager).
   - Admin account passwords are stored exclusively server-side as salted `scrypt` hashes (`ILMORA_ADMIN_PASSWORD_HASH` env variable or atomic `backend/data/admin_auth.json` initialized via one-time HTTPS setup and excluded from Git).
   - Active Admin Bearer tokens (`ui.adminAuthToken`) and backend secrets (`ui.adminBackendSecret`) remain in volatile session memory only and are wiped immediately on logout.
3. **Critical File Protection & Least Privilege**:
   - Remote GitHub commits via the backend explicitly block protected paths (`.git/**`, `*.jks`, `*.keystore`, `debug.keystore`, `.env*`, `local.properties`, `google-services.json`, `signingConfigs`).
   - Android uses zero-permission Photo Picker media selection (`PickVisualMedia`) and requests only permissions required for delivery GPS, foreground rider tracking, notifications, and verified APK installation (`usesCleartextTraffic="false"`).

---

## Backend Deployment & HTTPS Configuration (`/backend`)

The `/backend` directory is a zero-dependency Node.js HTTP server (`backend/server.js`) intended to run behind an **HTTPS reverse proxy or managed TLS platform** (Google Cloud Run, Render, Railway, Fly.io, or Nginx with Let's Encrypt).

### 1. Required Backend Environment Variables

Copy `backend/.env.example` to `backend/.env` (never commit `.env`) or configure these in your cloud host's Secret Manager:

| Variable | Required | Purpose |
| --- | --- | --- |
| `PORT` | Optional | Listening port (defaults to `8787`) |
| `GITHUB_OWNER` | Yes | `howiearn53-cyber` |
| `GITHUB_REPO` | Yes | `ilmora-technologies` |
| `GITHUB_DEFAULT_BRANCH` | Optional | Target branch (defaults to `main`) |
| `GITHUB_TOKEN` | Yes (for GitHub writes) | Fine-grained GitHub PAT scoped only to `howiearn53-cyber/ilmora-technologies` (`Contents: Read & Write`, `Metadata: Read`, `Actions: Read`) |
| `ILMORA_ADMIN_SECRET` | Yes (for GitHub writes) | Strong random secret authorizing `/api/github/*` write/release routes via `X-Ilmora-Admin-Secret` |
| `ILMORA_ADMIN_USERNAME` | Optional | Default Admin username hint (defaults to `ilmora_admin`) |
| `ILMORA_ADMIN_PASSWORD_HASH` | Recommended | Pre-hashed `scrypt$<saltHex>$<hashHex>` Admin password. If omitted on first boot, `/api/admin/auth/setup` allows a single one-time Admin initialization from the Admin Sign-In modal before locking permanently. |
| `ILMORA_ADMIN_SESSION_SECRET` | Recommended | Dedicated secret used to sign Admin `Bearer` session tokens (`8h` TTL) |
| `EXPECTED_PACKAGE_ID` | Yes | `com.aistudio.ilmora.kxmpzq` |
| `EXPECTED_SIGNING_SHA256` | Recommended | Expected signing certificate SHA-256 fingerprint |
| `ALLOWED_ORIGINS` | Optional | Comma-separated HTTPS origins allowed for browser CORS (empty blocks cross-origin browser calls) |

### 2. Running Locally or on a Host

```bash
cd backend
cp .env.example .env
# Populate secrets in .env (do not commit .env)
npm start
```

Deploy behind **HTTPS**, then enter your `https://...` backend URL inside the Staff Sign-In modal (for Admin authentication) and **Admin -> Technology Center -> Backend & Service Config** (for cross-device sync and release management).

---

## GitHub Releases & Android APK Update Configuration

### Release Pipeline (`.github/workflows/ilmora-release.yml`)
- Triggered manually via GitHub Actions or on pushing a `v*` tag (e.g., `v1.4.0`).
- Verifies `applicationId == com.aistudio.ilmora.kxmpzq`, semver `versionName`, strictly increasing `versionCode`, and runs JVM/Robolectric tests (`:app:testDebugUnitTest`).
- Signs the APK using temporary runner keystore decoding, verifies signatures with `apksigner`, computes SHA-256 checksums, and pauses at the protected **`ilmora-production`** GitHub Environment for Admin reviewer approval before publishing to GitHub Releases.

### Required GitHub Actions Secrets (Repo Settings -> Secrets and variables -> Actions)
- `ILMORA_KEYSTORE_BASE64`: Single-line Base64 encoding of your signing keystore.
- `ILMORA_KEYSTORE_PASSWORD`: Keystore password.
- `ILMORA_KEY_ALIAS`: Key alias inside the keystore.
- `ILMORA_KEY_PASSWORD`: Private key password.

> Never commit `.keystore`, `.jks`, `.env`, passwords, or tokens to Git.

### In-App Update Verification (`UpdateManager.kt`)
- Checks `APK/version.json` and GitHub Releases (`https://api.github.com/repos/howiearn53-cyber/ilmora-technologies/releases/latest`) every 12 hours via `WorkManager` (`UpdateCheckWorker.kt`) and manually via **Customer Menu (`⋮`) -> App Update**.
- Enforces **HTTPS-only** manifest and APK URLs, `packageName == com.aistudio.ilmora.kxmpzq`, strictly higher `versionCode`, full **SHA-256** checksum match, and matching **signing certificate fingerprint** before launching Android's package installer.

---

## Verification Commands

```bash
# Backend unit & integration tests
node --test backend/tests/server.test.js

# Android unit, Robolectric & Compose tests
gradle :app:testDebugUnitTest

# Build Android Debug APK
gradle :app:assembleDebug
```

# ILMORA Production Release Notes

## v1.7.0 (Build 8) — Premium Navy + Gold UI, Device Optimization, Zero-Auth Customer Experience & BI Command Center
- **Vibrant Navy + Gold Brand Identity & Dark Mode**: Upgraded native Material 3 (`#0B1F47` Navy + `#D97706`/`#F59E0B` Gold) and web design system with instant Light/Dark theme persistence (`ilmora_theme_v1`), brand-matched splash screen (`IlmoraSplashScreen.kt`), and Admin-configurable Home Banner (`store.homeBanner`) and Typography/Font-Scale preferences (`store.uiPrefs`).
- **Device Performance & Display Optimization Engine (`DeviceOptimizationHelper.kt`)**: Inspects device RAM, low-RAM flag, CPU cores, and system display density/font scale to select `performance`, `balanced`, or `high_quality` (`data-perf`) rendering tiers automatically while allowing manual overrides.
- **Frictionless Zero-Auth Customer UX & Privacy Protection**: Replaced customer login/password/OTP gates with automatic household local profiles (`ILM-10001+`) supporting local multi-profile switching, zero numeric stock exposure (`Available`, `Limited Stock`, `Out of Stock` only), Quick View modal, live Search autocomplete, 12-item catalog pagination, Makli FREE delivery (`Rs. 0`), and COD-only checkout.
- **Reliable Automatic App Updates & Verified SHA-256 Metadata**: Enabled default 6-hour `WorkManager` background polling (`autoUpdateEnabled = true`) alongside launch, foreground resume, and network-recovery update checks, cross-source SHA-256 checksum resolution across GitHub Releases, companion `.sha256`/`SHA256SUMS.txt` files, `APK/version.json`, and `ILMORA/Release/release.json`, and automated checksum sync via `scripts/prepare-release.sh`.
- **Admin Smart BI, Insights & Drill-Down Canvas**: Added memoized `computeReports()`, deterministic read-only `computeSmartBusinessInsights()`, interactive Revenue/Profit/Orders Drill-Down Modal, customizable Smart Report Canvas (`pinnedReports`), and 20-item Admin table pagination.

## v1.6.0 (Build 7) — Local Admin Random Password Generator & Android Keystore Management
- **100% Local Admin Authentication (`LocalAdminAuthManager.kt`)**: Removed backend, HTTPS API URL, Firebase, OTP, and GitHub dependencies from Admin sign-in; Admin username remains fixed read-only `admin`.
- **Cryptographically Secure Initial Setup (`SecureRandom`)**: Generates a 16-character strong Admin password (uppercase, lowercase, numbers, special characters) on first setup, displays it clearly with **Copy** and **Show/Hide** controls, and requires explicit confirmation before persisting.
- **Android Keystore + Salted PBKDF2 Storage**: Stores a salted `PBKDF2WithHmacSHA256` (`120,000` iterations) hash encrypted via **Android Keystore AES-256-GCM** (`MODE_PRIVATE` SharedPreferences), persisting across app updates without plaintext storage or resets.
- **Optional Password Management & Role Isolation**: Added **Admin Settings → Security → Change Admin Password** (requiring `Current Password`, `New Password`, and `Confirm New Password`) with immediate invalidation of the old password and older sessions, while preserving Rider isolation and documenting the device-local limitation.

## v1.5.0 (Build 6) — Fixed Admin Authentication, Initial Password Setup & Authorized Recovery
- **Fixed Admin Username (`admin`)**: Standardized the single active Admin username to locked read-only `admin` with seamless migration of any legacy Admin store records without resetting existing credentials.
- **Initial Password Creation & Optional Change Password**: Added first-run Admin password setup with strength meter and confirmation, plus an optional **Admin Account → Change Password** workflow inside System Settings (`Current Password`, `New Password`, `Confirm New Password`) that immediately invalidates previous passwords and older tokens.
- **Authorized Server Recovery & Automatic Backend Connection**: Removed manual Backend URL input from Admin Login via BuildConfig/ConfigStore automatic HTTPS wiring, added rate-limited server-secret Admin password recovery (`/api/admin/auth/recover`), and enforced strict Admin vs Rider session/credential separation.

## v1.4.0 (Build 5) — Customer Menu Redesign, AI Smart Shop Assistant & Secure App Update
- **Redesigned 3-Option Customer Menu**: Streamlined the Customer Menu strictly to **Smart Shop Assistant**, **Family Shopping List**, and **App Update**, removing legacy obsolete customer menu items and routes while keeping Admin and Rider systems intact.
- **AI Smart Shop Assistant (Firebase AI Logic + App Check)**: Added natural-language product discovery in English and Urdu, complementary in-stock recommendations, clear handling of out-of-stock/unavailable requests, live catalog prices/images/stock, and direct `+ Cart` / `+ List` actions.
- **Upgraded Family Shopping List & Cross-Device Sync**: Added inline item editing, `Pending` vs `Purchased` status badges and filters, progress bar, pending/total cost estimates, out-of-stock warnings, bulk pending-to-cart add, and authenticated HTTPS cross-device sync under permanent Customer IDs (`ILM-10001+`).
- **Dedicated App Update Screen**: Consolidated ILMORA app update info, release notes, SHA-256 preview, live download percentage bar, cancel/retry buttons, install-permission prompts, and verified `FileProvider` APK installation into a single focused screen.

## v1.3.0 (Build 4) — Production Update Automation, Financial Ledger & Admin Command Center
- **Automated App Updates**: Added 12-hour `WorkManager` background update checks, network-recovery checks, single-notification-per-version alerts, and resumable/fail-closed SHA-256 & signing APK verification.
- **GitHub CI/CD & Rollback Pinning**: Added `.github/workflows/ilmora-release.yml` with `ilmora-production` Admin approval gate, `APK/version.json` canonical metadata, and non-destructive Admin release metadata pinning (`rollback: true`).
- **Complete Financial & COD Ledger**: Integrated Chart of Accounts, 9 Expense Categories, COD Verification, Rider Cash/Digital Settlements, Supplier/Purchase Ledgers, Opening Balances, Daily Closing, and CSV/Print Financial Reports.

## v1.2.0 (Build 3) — Storefront Navigation, Smart Assistant & Support Modules
- Added Three-Dot Navigation Menu, Smart Shopping Assistant, Family Shopping List, and Admin Overview/Audit Command Center.

## v1.1.0 (Build 2) — Live Rider Tracking, Route Optimization & Order Timeline
- Added Makli delivery GPS verification, 4-stage order tracking timeline, Customer Address Book, Favorites, and Verified Positive Reviews.

## v1.0.0 (Build 1) — Initial ILMORA Home Delivery Release
- Launched Customer Storefront, Account Login/Session persistence, Cart & Checkout, Rider Portal, and Admin Store Management.

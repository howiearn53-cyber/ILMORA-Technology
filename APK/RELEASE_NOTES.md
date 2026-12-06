# ILMORA Production Release Notes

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

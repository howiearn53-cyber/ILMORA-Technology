ILMORA HOME DELIVERY SERVICE — Web Deployment Package
ILMORA TECHNOLOGIES

Version Separation:
- Web Application Version: 1.7.0 (this web-dist/index.html bundle)
- Companion Android APK: versionName 1.7.0 | versionCode 8 (com.aistudio.ilmora.kxmpzq)
- Official GitHub Repository: https://github.com/howiearn53-cyber/ILMORA-Technology

Included Files:
- index.html : Complete self-contained ILMORA Web Application containing:
  * Customer Storefront (Navy + Gold theme with Light/Dark Mode, Device Performance Optimization tiers, Quick View, Search Autocomplete, 12/page catalog pagination, English / Urdu RTL, Favorites, Public Reviews, Zero-Auth Household Local Profiles, Cart, Makli FREE COD Checkout with GPS & Address Book, 4-Stage Order Timeline, Personal Customer COD & Account Ledger)
  * 3-Option Customer Menu: Smart Shop Assistant (Firebase AI Logic in Android), Family Shopping List (multi-list editing, status filters, cost estimates, HTTPS cross-device sync), and App Update (automatic 6h + launch/resume & manual GitHub Releases SHA-256 verification inside Android)
  * Rider Delivery & COD Settlement Portal
  * Admin Command Center (Orders, Customers, Products & Warehouses, Double-Entry Financial Ledger & 15 Financial Reports, Memoized BI + Smart Business Insights + Drill-Down Modal + Customizable Report Canvas, Home Banner & Typography Settings, Rider Fleet, GitHub Control Center, App Update Management & Rollback Pinning, System Settings, Audit Logs, JSON Backup & Restore)

Deployment & Security Instructions:
1. Static Web Hosting:
   - Upload web-dist/index.html to an HTTPS host (Cloudflare Pages, Netlify, Vercel, Firebase Hosting, or cPanel over TLS).
   - Never serve Admin panels over plain HTTP in production.
2. Optional Backend Deployment (HTTPS for GitHub Publishing & Shopping List Sync Only):
   - Admin authentication in Android and Web runs 100% locally without any external backend dependency.
   - If deploying the optional /backend server (backend/server.js) for customer shopping-list sync or GitHub Control Center release publishing, configure secrets strictly in backend environment variables (never in index.html, JavaScript, APK resources, or documentation):
     * GITHUB_TOKEN (scoped to howiearn53-cyber/ILMORA-Technology)
     * ILMORA_ADMIN_SECRET (authorizing /api/github/* write/release routes)
     * ALLOWED_ORIGINS (set to your exact HTTPS Web App origin when hosting externally)
3. Staff Access & Device-Local Admin Security:
   - Tap the ILMORA logo 5 times to open Staff Sign In.
   - Admin: Fixed username "admin". On first setup, a strong random password is generated locally (SecureRandom in Android; Web Crypto in standalone browser), displayed with Copy and Show/Hide options, confirmed by the Admin, and stored as a salted PBKDF2-HMAC-SHA256 hash protected by Android Keystore AES-256-GCM encryption in Android (or Web Crypto salted hash in browser localStorage).
   - Admin Settings -> Security -> Change Admin Password allows optional password rotation anytime and immediately invalidates the old password and older sessions.
   - Device-Local Limitation: Local Admin authentication and password changes apply strictly to the current device/browser and do not automatically sync across multiple devices.
   - Rider: Enter the Rider username and passcode configured inside Admin -> Riders (isolated from Admin credentials).

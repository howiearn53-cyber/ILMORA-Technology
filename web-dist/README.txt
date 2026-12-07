ILMORA HOME DELIVERY SERVICE — Web Deployment Package
ILMORA TECHNOLOGIES

Version Separation:
- Web Application Version: 1.4.0 (this web-dist/index.html bundle)
- Companion Android APK: versionName 1.4.0 | versionCode 5 (com.aistudio.ilmora.kxmpzq)
- Official GitHub Repository: https://github.com/howiearn53-cyber/ilmora-technologies

Included Files:
- index.html : Complete self-contained ILMORA Web Application containing:
  * Customer Storefront (English / Urdu RTL, Favorites, Product Detail, Reviews, Cart, Makli COD Checkout with GPS & Address Book, 4-Stage Order Timeline, Personal Customer COD & Account Ledger)
  * 3-Option Customer Menu: Smart Shop Assistant (Firebase AI Logic in Android), Family Shopping List (multi-list editing, status filters, cost estimates, HTTPS cross-device sync), and App Update (GitHub Releases verification inside Android)
  * Rider Delivery & COD Settlement Portal
  * Admin Command Center (Orders, Customers, Products & Warehouses, Double-Entry Financial Ledger & 15 Financial Reports, Rider Fleet, GitHub Control Center, App Update Management & Rollback Pinning, System Settings, Audit Logs, JSON Backup & Restore)

Deployment & Security Instructions:
1. Static Web Hosting:
   - Upload web-dist/index.html to an HTTPS host (Cloudflare Pages, Netlify, Vercel, Firebase Hosting, or cPanel over TLS).
   - Never serve Admin panels over plain HTTP in production.
2. Backend Deployment (HTTPS Required for Admin Sign-In, Sync & GitHub Releases):
   - Deploy the /backend Node.js server (backend/server.js) over HTTPS.
   - Configure all secrets strictly in backend environment variables (see backend/.env.example):
     * GITHUB_TOKEN (scoped to howiearn53-cyber/ilmora-technologies)
     * ILMORA_ADMIN_SECRET (Admin API secret for /api/github/* routes)
     * ILMORA_ADMIN_USERNAME and ILMORA_ADMIN_PASSWORD_HASH (or complete the one-time HTTPS first-run setup when signing in as Admin for the first time)
     * ILMORA_ADMIN_SESSION_SECRET (for signing short-lived Bearer session tokens)
     * ALLOWED_ORIGINS (set to your exact HTTPS Web App origin when hosting index.html externally)
   - Never place GITHUB_TOKEN, ILMORA_ADMIN_SECRET, or plaintext Admin passwords inside index.html, JavaScript, APK resources, or documentation.
3. Staff Access:
   - Tap the ILMORA logo 5 times to open Staff Sign In.
   - Admin: Enter your HTTPS Backend URL, Admin username, and password (verified server-side against salted scrypt hashes; never stored in client code).
   - Rider: Enter the Rider username and passcode configured inside Admin -> Riders.

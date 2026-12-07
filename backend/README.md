# ILMORA Technologies — Secure Backend (Admin Auth, Sync & GitHub Control)

This Node.js service (`backend/server.js`, API `1.4.0`, supporting Web App `1.4.0` and Android APK `versionName 1.4.0` / `versionCode 5`) keeps `GITHUB_TOKEN`, `ILMORA_ADMIN_SECRET`, and `scrypt` Admin credentials strictly off the Android APK and client JavaScript.

## Architecture

```text
ILMORA Android App / Web Admin
        │  HTTPS (Bearer token for Admin sessions; X-Ilmora-Admin-Secret for GitHub writes)
        ▼
ILMORA Secure Backend (server.js)
        │  HTTPS + server-side Bearer GITHUB_TOKEN
        ▼
GitHub REST & Uploads API (howiearn53-cyber/ilmora-technologies)
```

## Required Environment Variables

Configure these in `.env` (copied from `backend/.env.example`, never committed) or your hosting provider's Secret Manager:

1. `GITHUB_TOKEN`: Fine-grained GitHub Personal Access Token scoped **only** to `howiearn53-cyber/ilmora-technologies` with:
   - **Contents**: Read & Write (controlled file commits and publishing releases/APK assets)
   - **Metadata**: Read-only
   - **Actions**: Read-only (optional, for workflow runs)
2. `ILMORA_ADMIN_SECRET`: Strong random secret entered by the Admin at runtime inside `Technology Center -> GitHub Control Center` (never hardcoded in the APK or HTML).
3. `ILMORA_ADMIN_USERNAME`: Default Admin username hint (`ilmora_admin`).
4. `ILMORA_ADMIN_PASSWORD_HASH`: Salted `scrypt$<saltHex>$<hashHex>` password hash. If omitted before first startup, the backend starts in one-time setup mode (`POST /api/admin/auth/setup`) until the first Admin account is initialized.
5. `ILMORA_ADMIN_SESSION_SECRET`: Secret used to sign HMAC-SHA256 Admin `Bearer` tokens (`8h` expiration; falls back to an in-memory random 32-byte key on startup if unset).
6. `EXPECTED_PACKAGE_ID`: `com.aistudio.ilmora.kxmpzq`
7. `EXPECTED_SIGNING_SHA256` *(optional)*: Uppercase colon-separated signing certificate SHA-256 fingerprint.
8. `ALLOWED_ORIGINS` *(optional)*: Comma-separated HTTPS origins for browser CORS when serving `web-dist/index.html` separately.

## Endpoints

### Health, Updates & Customer Sync
- `GET /health` — Server status, backend version (`1.4.0`), and readiness flags (never exposes secrets).
- `GET /api/updates/latest` — Public read-only latest compatible APK release manifest.
- `POST /api/updates/telemetry` — Privacy-respecting version check-in (`versionCode`, `versionName` only; zero customer PII).
- `POST /api/customer/shopping-lists/sync` — Account-verified cross-device Family Shopping List merge/sync.

### Backend Admin Authentication (`scrypt` + HMAC Bearer Tokens)
- `GET /api/admin/auth/status` — Reports whether the backend is initialized or awaiting first-run Admin setup.
- `POST /api/admin/auth/setup` — One-time initial Admin registration when neither `ILMORA_ADMIN_PASSWORD_HASH` nor `backend/data/admin_auth.json` exists.
- `POST /api/admin/auth/login` — Rate-limited login returning a signed `Bearer` session token.
- `GET /api/admin/auth/session` — Validates the current `Authorization: Bearer <token>` session.
- `POST /api/admin/auth/logout` — Revokes the active session token `jti`.
- `POST /api/admin/auth/change-password` — Verifies current password and rotates the stored `scrypt` hash (for non-env-managed Admin accounts).

### GitHub Control & Release Publishing (`X-Ilmora-Admin-Secret` Required)
- `GET /api/github/status` — Verifies backend GitHub token & repository reachability.
- `GET /api/github/overview` — Proxies repository overview, branches, commits, tags, releases, actions, and files.
- `POST /api/github/files/commit` — Controlled file edit/create/upload with critical-path protection and commit logging.
- `POST /api/github/releases/upload-and-publish` — Verifies APK ZIP header & SHA-256, creates GitHub release, uploads APK + `version.json`, publishes release, and verifies asset URL reachability.

## Deployment & Testing

```bash
cd backend
cp .env.example .env
npm start
```

Run backend tests:
```bash
node --test backend/tests/server.test.js
```

Deploy over **HTTPS** (Cloud Run, Render, Railway, Fly.io, or Nginx reverse proxy with TLS) and enter your HTTPS backend URL in the Staff Sign-In modal and **Admin -> Technology Center -> Backend & Service Config**.

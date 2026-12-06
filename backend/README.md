# ILMORA Technologies — Secure GitHub Control & Release Backend

This backend keeps GitHub Personal Access Tokens (`GITHUB_TOKEN`) and Admin write authorization (`ILMORA_ADMIN_SECRET`) strictly off the Android device.

## Architecture

```text
ILMORA Android App / Web Admin
        │  HTTPS (X-Ilmora-Admin-Secret for Admin writes only)
        ▼
ILMORA Secure Backend (server.js)
        │  HTTPS + server-side Bearer GITHUB_TOKEN
        ▼
GitHub REST & Uploads API (howiearn53-cyber/ilmora-technologies)
```

## Required Environment Variables

1. `GITHUB_TOKEN`: Fine-grained GitHub Personal Access Token scoped **only** to `howiearn53-cyber/ilmora-technologies` with:
   - **Contents**: Read & Write (for controlled file commits and publishing releases/APK assets)
   - **Metadata**: Read-only
   - **Actions**: Read-only (optional, for workflow runs)
2. `ILMORA_ADMIN_SECRET`: Long random secret entered by the Admin at runtime inside `Technology Center → App Update Management / Backend Config` (never hardcoded in the APK).
3. `EXPECTED_PACKAGE_ID`: `com.aistudio.ilmora.kxmpzq`

## Endpoints

- `GET /health` — Server status and configuration readiness (never exposes secrets).
- `GET /api/updates/latest` — Public read-only latest compatible release manifest.
- `POST /api/updates/telemetry` — Privacy-respecting version check-in (`versionCode`, `versionName` only; zero customer PII).
- `GET /api/github/status` — *(Admin auth)* Verifies backend token & repository reachability.
- `GET /api/github/overview` — *(Admin auth)* Proxies repository overview, branches, commits, tags, releases, actions, and files.
- `POST /api/github/files/commit` — *(Admin auth)* Controlled file edit/create/upload with critical-path protection and commit logging.
- `POST /api/github/releases/upload-and-publish` — *(Admin auth)* Verifies APK ZIP header & SHA-256, creates GitHub release, uploads APK + `version.json`, publishes release, and verifies asset URL reachability.

## Deployment

```bash
cd backend
npm start
```

Deploy over **HTTPS** (Cloud Run, Render, Railway, Fly.io, or Nginx reverse proxy with TLS) and paste your HTTPS backend URL into **Admin → Technology Center → Backend & Service Config**.

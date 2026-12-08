# ILMORA Technologies — Production APK Release & Update Infrastructure

Official repository: `https://github.com/howiearn53-cyber/ILMORA-Technology`
Android Application ID (`packageName`): `com.aistudio.ilmora.kxmpzq`
Current Android APK Release: `versionName = "1.7.0"`, `versionCode = 8` (Companion Web App: `1.7.0`)

## Folder Structure

- `APK/version.json` — Authoritative signed release metadata read by the ILMORA Android app (`raw.githubusercontent.com/.../APK/version.json` + GitHub Releases). Supports Admin-controlled release pinning (`"rollback": true`) without downgrading APKs.
- `APK/RELEASE_NOTES.md` — Changelog across ILMORA production builds (`v1.0.0` through current release).
- `APK/RELEASE_CHECKLIST.md` — Repeatable step-by-step release and upgrade verification checklist.
- `scripts/prepare-release.sh` — Helper script that inspects the compiled APK via `aapt2`/`apksigner`/`sha256sum` and syncs `ILMORA/Release/ILMORA_vX.Y.Z.apk`, `APK/version.json`, `ILMORA/Release/release.json`, and `ILMORA/Release/SHA256SUMS.txt`.
- `APK/WORKFLOW_REFERENCE.yml` — Exact synchronized copy of `.github/workflows/ilmora-release.yml`.
- `APK/releases/` — Placeholder directory for local staging only; `.apk` binaries are excluded via `.gitignore` and published exclusively as GitHub Release assets.

## How Production Releases Work

1. **Automated Build & Verification (`.github/workflows/ilmora-release.yml`)**
   - Triggers manually via **Actions -> ILMORA Production APK Release -> Run workflow** or automatically on pushing a `v*` Git tag (`v1.6.0`, `v1.7.0`, etc.).
   - Validates `applicationId == com.aistudio.ilmora.kxmpzq`, valid semver `versionName`, and strictly increasing `versionCode` (blocks duplicate/lower builds).
   - Executes unit & Robolectric verification (`gradle :app:testDebugUnitTest`).
   - Decodes the signing keystore into temporary runner storage, signs the APK with APK Signature Scheme v1/v2/v3, runs `apksigner verify` and `aapt2 dump badging`, and computes exact `sha256`, `apkSizeBytes`, and `signingSha256`.

2. **Admin Approval Gate (`ilmora-production` Environment)**
   - Job `publish_approved_release` pauses at the protected GitHub Environment **`ilmora-production`**.
   - Only designated Admin reviewers can approve publishing to customers.

3. **One-Time GitHub Repository Configuration (Owner Action Required)**
   - **Create Protected Environment**:
     1. Open GitHub Repo -> **Settings -> Environments -> New environment** named `ilmora-production`.
     2. Enable **Required reviewers** and add the Admin GitHub account(s).
     3. Restrict deployment branches if desired (e.g. `main` and `v*` tags).
   - **Add Required GitHub Actions Secrets** (**Settings -> Secrets and variables -> Actions**):
     - `ILMORA_KEYSTORE_BASE64`: Base64-encoded `.keystore` / `.jks` signing file (single line, generated via `base64 -w 0 <keystore-file>`).
     - `ILMORA_KEYSTORE_PASSWORD`: Keystore password.
     - `ILMORA_KEY_ALIAS`: Signing key alias inside the keystore (e.g., `androiddebugkey` for existing AI Studio install continuity, or `upload` for Play upload key).
     - `ILMORA_KEY_PASSWORD`: Private key password for that alias.
   - **Never commit** `.keystore`, `.jks`, `.env`, passwords, or GitHub PATs into the repository.

4. **Customer Automatic & Manual Updates**
   - **Automatic Time-to-Time Checks (Default Enabled)**: `autoUpdateEnabled` defaults to `true`. Android `WorkManager` (`UpdateCheckWorker`) checks every **6 hours** when connected (`NetworkType.CONNECTED`) and battery is not low, alongside rate-limited checks on app launch, foreground resume, and connectivity recovery—posting a single deduplicated Android notification or prompt per verified version (`POST_NOTIFICATIONS` respected).
   - **Manual Check**: Available anytime in **Customer Menu (`⋮`) -> App Update** (and for staff diagnostics inside **Admin -> Technology Center -> App Update Management**).
   - **Security Enforcement**: Resolves checksums across GitHub Releases, companion `.sha256`/`SHA256SUMS.txt` assets, `APK/version.json`, and `ILMORA/Release/release.json`. Fails closed unless the APK URL is HTTPS, `sha256` is valid and matches the downloaded file, `packageName == com.aistudio.ilmora.kxmpzq`, `versionCode` is strictly higher than the installed build, and the signing certificate matches the installed ILMORA signature.
   - **Admin Rollback**: From **Admin -> Technology Center -> App Update Management**, Admin can click **Pin Metadata** to update `APK/version.json` with `"rollback": true` targeting a prior release so users on older versions stop updating to a recalled release.

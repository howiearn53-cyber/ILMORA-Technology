#!/usr/bin/env bash
set -euo pipefail

# ILMORA Production Release Packaging & Checksum Synchronization Helper
# Usage:
#   ./scripts/prepare-release.sh [path/to/signed-app.apk] [--mandatory] [--importance optional|important|mandatory] [--min-supported 1]

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

APK_INPUT=""
MANDATORY="false"
IMPORTANCE="optional"
MIN_SUPPORTED="1"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --mandatory)
      MANDATORY="true"
      IMPORTANCE="mandatory"
      shift
      ;;
    --importance)
      IMPORTANCE="${2:-optional}"
      shift 2
      ;;
    --min-supported)
      MIN_SUPPORTED="${2:-1}"
      shift 2
      ;;
    *)
      APK_INPUT="$1"
      shift
      ;;
  esac
done

if [[ -z "$APK_INPUT" ]]; then
  if [[ -f ".build-outputs/app-debug.apk" ]]; then
    APK_INPUT=".build-outputs/app-debug.apk"
  elif [[ -f "app/build/outputs/apk/release/app-release.apk" ]]; then
    APK_INPUT="app/build/outputs/apk/release/app-release.apk"
  elif [[ -f "app/build/outputs/apk/debug/app-debug.apk" ]]; then
    APK_INPUT="app/build/outputs/apk/debug/app-debug.apk"
  else
    echo "Error: No compiled APK found. Run ./gradlew :app:assembleDebug (or assembleRelease) or pass the APK path." >&2
    exit 1
  fi
fi

if [[ ! -f "$APK_INPUT" ]]; then
  echo "Error: APK file not found at '$APK_INPUT'." >&2
  exit 1
fi

SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$SDK_ROOT" ]] || [[ ! -d "$SDK_ROOT/build-tools" ]]; then
  echo "Error: ANDROID_SDK_ROOT / build-tools not found." >&2
  exit 1
fi

BUILD_TOOLS_DIR="$(find "$SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n1)"
BADGING_ALL="$("$BUILD_TOOLS_DIR/aapt2" dump badging "$APK_INPUT")"
BADGING="$(printf '%s\n' "$BADGING_ALL" | sed -n '1,5p')"
PKG_ID="$(printf '%s\n' "$BADGING" | sed -nE "s/.*package: name='([^']+)'.*/\1/p" | sed -n '1p')"
VERSION_CODE="$(printf '%s\n' "$BADGING" | sed -nE "s/.*versionCode='([0-9]+)'.*/\1/p" | sed -n '1p')"
VERSION_NAME="$(printf '%s\n' "$BADGING" | sed -nE "s/.*versionName='([^']+)'.*/\1/p" | sed -n '1p')"

if [[ "$PKG_ID" != "com.aistudio.ilmora.kxmpzq" ]]; then
  echo "Error: Package ID mismatch ('$PKG_ID'). Expected 'com.aistudio.ilmora.kxmpzq'." >&2
  exit 1
fi
if [[ -z "$VERSION_CODE" ]] || [[ -z "$VERSION_NAME" ]]; then
  echo "Error: Could not extract versionCode or versionName from '$APK_INPUT'." >&2
  exit 1
fi

CERT_REPORT="$("$BUILD_TOOLS_DIR/apksigner" verify --print-certs --verbose "$APK_INPUT")"
SIGNING_SHA256="$(printf '%s\n' "$CERT_REPORT" | sed -nE 's/.*certificate SHA-256 digest: ([0-9a-fA-F]+).*/\1/p' | sed -n '1p' | tr '[:lower:]' '[:upper:]' | sed 's/\(..\)/\1:/g; s/:$//')"
if [[ -z "$SIGNING_SHA256" ]]; then
  echo "Error: APK signature verification failed for '$APK_INPUT'." >&2
  exit 1
fi

APK_SHA256="$(sha256sum "$APK_INPUT" | awk '{print tolower($1)}')"
APK_SIZE_BYTES="$(stat -c%s "$APK_INPUT")"
if [[ ${#APK_SHA256} -ne 64 ]]; then
  echo "Error: Failed to compute valid 64-character SHA-256 checksum." >&2
  exit 1
fi

RELEASE_TAG="v${VERSION_NAME}"
APK_FILENAME="ILMORA_${RELEASE_TAG}.apk"
RELEASE_DIR="ILMORA/Release"
mkdir -p "$RELEASE_DIR" "APK"
rm -f "$RELEASE_DIR"/ILMORA*.apk
cp "$APK_INPUT" "$RELEASE_DIR/$APK_FILENAME"

TODAY="$(date -u +%Y-%m-%d)"
REPO_SLUG="howiearn53-cyber/ILMORA-Technology"
APK_URL="https://github.com/${REPO_SLUG}/releases/download/${RELEASE_TAG}/${APK_FILENAME}"

node -e '
  const fs = require("fs");
  const versionName = process.argv[1];
  const versionCode = Number(process.argv[2]);
  const releaseTag = process.argv[3];
  const apkUrl = process.argv[4];
  const sha256 = process.argv[5];
  const sizeBytes = Number(process.argv[6]);
  const signingSha256 = process.argv[7];
  const mandatory = process.argv[8] === "true" || process.argv[9] === "mandatory";
  const importance = mandatory ? "mandatory" : process.argv[9];
  const minSupported = Math.max(1, Number(process.argv[10]) || 1);
  const releaseDate = process.argv[11];
  const apkFileName = process.argv[12];
  const repoSlug = process.argv[13];

  let notes = `ILMORA ${releaseTag} (Build ${versionCode})`;
  if (fs.existsSync("APK/RELEASE_NOTES.md")) {
    const rawNotes = fs.readFileSync("APK/RELEASE_NOTES.md", "utf8");
    const marker = `## ${releaseTag}`;
    const idx = rawNotes.indexOf(marker);
    if (idx >= 0) {
      const rest = rawNotes.slice(idx);
      const nextIdx = rest.indexOf("\n## ", marker.length);
      notes = (nextIdx > 0 ? rest.slice(0, nextIdx) : rest).trim();
    }
  }

  const apkVersionJson = {
    applicationName: "ILMORA",
    appName: "ILMORA",
    packageName: "com.aistudio.ilmora.kxmpzq",
    packageId: "com.aistudio.ilmora.kxmpzq",
    versionName,
    versionCode,
    releaseTag,
    releaseTitle: `ILMORA ${releaseTag} (Build ${versionCode})`,
    apkUrl,
    apkDownloadUrl: apkUrl,
    sha256,
    apkSha256: sha256,
    apkSizeBytes: sizeBytes,
    signingSha256,
    mandatory,
    mandatoryUpdate: mandatory,
    importance,
    minimumSupportedVersion: minSupported,
    rollback: false,
    releaseNotes: notes.slice(0, 3500),
    releaseDate,
  };
  fs.writeFileSync("APK/version.json", JSON.stringify(apkVersionJson, null, 2) + "\n");

  const releaseJson = {
    applicationName: "ILMORA",
    packageName: "com.aistudio.ilmora.kxmpzq",
    versionName,
    versionCode,
    releaseTag,
    releaseTitle: `ILMORA ${releaseTag} (Build ${versionCode})`,
    apkFileName,
    apkDownloadUrl: apkUrl,
    sha256,
    apkSizeBytes: sizeBytes,
    signingSha256,
    repository: `https://github.com/${repoSlug}`,
    releaseDate,
    mandatory,
    importance,
    minimumSupportedVersion: minSupported,
  };
  fs.writeFileSync("ILMORA/Release/release.json", JSON.stringify(releaseJson, null, 2) + "\n");
' \
  "$VERSION_NAME" "$VERSION_CODE" "$RELEASE_TAG" "$APK_URL" "$APK_SHA256" "$APK_SIZE_BYTES" \
  "$SIGNING_SHA256" "$MANDATORY" "$IMPORTANCE" "$MIN_SUPPORTED" "$TODAY" "$APK_FILENAME" "$REPO_SLUG"

(
  cd "$RELEASE_DIR"
  sha256sum "$APK_FILENAME" "release.json" "RELEASE_NOTES.md" > "SHA256SUMS.txt"
)

echo "Prepared ILMORA ${RELEASE_TAG} (Build ${VERSION_CODE}):"
echo "  APK:         ${RELEASE_DIR}/${APK_FILENAME} (${APK_SIZE_BYTES} bytes)"
echo "  SHA-256:     ${APK_SHA256}"
echo "  Signing Cert:${SIGNING_SHA256}"
echo "  Manifests:   APK/version.json, ${RELEASE_DIR}/release.json, ${RELEASE_DIR}/SHA256SUMS.txt"

#!/usr/bin/env bash
# Verifies that an APK targets the expected package, includes the album widget and is signed
# with the personal release certificate before copying it to the shared folder.
set -euo pipefail

APK="${1:?Usage: $0 <apk-file>}"
EXPECTED_PACKAGE="${EXPECTED_PACKAGE:-com.takasu.wallhaven}"
EXPECTED_CERT_SHA256="${EXPECTED_CERT_SHA256:-10366f57b970f9e402c7884648c03ceca00d222f75928c5b0582a7bee1fad572}"

fail() {
	echo "[verify-apk] $*" >&2
	exit 1
}

[[ -f "$APK" ]] || fail "APK not found: $APK"
command -v aapt >/dev/null 2>&1 || fail "aapt is required to verify the APK"

BADGING="$(aapt dump badging "$APK")"
PACKAGE="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<<"$BADGING" | head -n1)"
VERSION_CODE="$(sed -n "s/^package: name='[^']*' versionCode='\([^']*\)'.*/\1/p" <<<"$BADGING" | head -n1)"
VERSION_NAME="$(sed -n "s/^package: name='[^']*' versionCode='[^']*' versionName='\([^']*\)'.*/\1/p" <<<"$BADGING" | head -n1)"

[[ "$PACKAGE" == "$EXPECTED_PACKAGE" ]] || fail "unexpected package '${PACKAGE}' (expected '${EXPECTED_PACKAGE}')"
[[ -n "$VERSION_NAME" && -n "$VERSION_CODE" ]] || fail "could not read version metadata"

MANIFEST="$(aapt dump xmltree "$APK" AndroidManifest.xml)"
grep -q 'AlbumWidgetProvider' <<<"$MANIFEST" || fail "AlbumWidgetProvider missing from AndroidManifest.xml"
grep -q 'AlbumWidgetConfigActivity' <<<"$MANIFEST" || fail "AlbumWidgetConfigActivity missing from AndroidManifest.xml"

if command -v apksigner >/dev/null 2>&1; then
	CERT_SHA256="$(apksigner verify --print-certs "$APK" | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' | head -n1)"
	[[ "$CERT_SHA256" == "$EXPECTED_CERT_SHA256" ]] || fail "unexpected signing certificate '${CERT_SHA256}'"
else
	CERT_SHA256="unverified"
fi

echo "package=${PACKAGE} version_name=${VERSION_NAME} version_code=${VERSION_CODE} cert_sha256=${CERT_SHA256}"

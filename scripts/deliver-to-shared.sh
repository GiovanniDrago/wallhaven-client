#!/usr/bin/env bash
# Copies a verified test or official APK into the shared folder, replacing older Wallhaven builds
# so the phone always finds the latest intended artifact.
set -euo pipefail

if [[ $# -lt 1 ]]; then
	echo "Usage: $0 <apk-file> --kind test|official" >&2
	exit 1
fi

APK_SOURCE="$1"
shift
KIND=""
while [[ $# -gt 0 ]]; do
	case "$1" in
		--kind)
			KIND="${2:-}"
			shift 2
			;;
		*)
			echo "Unknown argument: $1" >&2
			exit 1
			;;
	esac
done

if [[ "$KIND" != "test" && "$KIND" != "official" ]]; then
	echo "Usage: $0 <apk-file> --kind test|official" >&2
	exit 1
fi

REPO_ROOT="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
DEST="${DEST:-/mnt/shared/debian/wallhaven-client}"
VERIFY="${REPO_ROOT}/scripts/verify-apk.sh"

[[ -f "$APK_SOURCE" ]] || { echo "[deliver] APK not found: $APK_SOURCE" >&2; exit 1; }
[[ -x "$VERIFY" ]] || { echo "[deliver] Missing verify script: $VERIFY" >&2; exit 1; }

WORKDIR="$(mktemp -d)"
trap 'rm -rf "$WORKDIR"' EXIT

APK_NAME="$(basename "$APK_SOURCE")"
cp "$APK_SOURCE" "$WORKDIR/$APK_NAME"
META="$("$VERIFY" "$WORKDIR/$APK_NAME")"
VERSION_NAME="$(sed -n 's/.*version_name=\([^ ]*\).*/\1/p' <<<"$META")"
VERSION_CODE="$(sed -n 's/.*version_code=\([^ ]*\).*/\1/p' <<<"$META")"

mkdir -p "$DEST"
rm -f "$DEST"/WallhavenClient-*.apk "$DEST"/WallhavenClient-*.apk.sha256 "$DEST"/SHA256.txt "$DEST"/LEGGIMI.txt

cp "$WORKDIR/$APK_NAME" "$DEST/$APK_NAME"
(cd "$DEST" && sha256sum "$APK_NAME" > "${APK_NAME}.sha256")
cp "$DEST/$APK_NAME" "$DEST/WallhavenClient-latest.apk"
(cd "$DEST" && sha256sum "WallhavenClient-latest.apk" > "WallhavenClient-latest.apk.sha256")
(cd "$DEST" && sha256sum "$APK_NAME" > SHA256.txt)
CHECKSUM="$(sha256sum "$DEST/$APK_NAME" | cut -d' ' -f1)"

if [[ "$KIND" == "test" ]]; then
	HEADER="Wallhaven Client TEST BUILD - istruzioni"
	WARNING="ATTENZIONE: questa e' una build di test, non una release ufficiale."
else
	HEADER="Wallhaven Client - istruzioni"
	WARNING="Release ufficiale firmata con la chiave personale."
fi

cat > "$DEST/LEGGIMI.txt" <<EOF
${HEADER}

${WARNING}
Versione: ${VERSION_NAME} (versionCode ${VERSION_CODE})

1) INSTALLA L'APK
   - Apri ${APK_NAME} con l'app File del telefono.
   - Consenti "installa da origini sconosciute" se richiesto.
   - applicationId: com.takasu.wallhaven
   - SHA-256 dell'APK: ${CHECKSUM}

2) WIDGET
   - Dopo l'installazione, tieni premuta la home e scegli Widget > "Carosello album".
   - Scegli un album con almeno un'immagine gia' memorizzata in cache.

3) API KEY (opzionale, serve per NSFW)
   - Apri https://wallhaven.cc/settings/account sul telefono e copia la API key.
   - Incollala in Impostazioni dentro l'app: viene cifrata con Android Keystore e non finisce
     mai nel database dei wallpaper.

4) SICUREZZA
   - Questa cartella e' visibile dal telefono: non lasciarci chiavi.
   - Il keystore di firma e la sua password restano solo su Debian (~/.android-keystores/).
EOF

echo "Delivered ${APK_NAME} (${KIND}) to ${DEST}"
echo "SHA-256: ${CHECKSUM}"

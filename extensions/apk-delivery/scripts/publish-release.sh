#!/usr/bin/env bash
# Merges a validated feature branch into main, tags an official vX.Y.Z release, waits for the
# Android Publish Build workflow and delivers that release's APK to the Debian shared folder.
set -euo pipefail

if [[ $# -ne 1 ]]; then
	echo "Usage: $0 <vX.Y.Z>" >&2
	exit 1
fi
TAG="$1"
if [[ "$TAG" != v* || ! "${TAG#v}" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
	echo "Invalid tag '$TAG'. Expected vX.Y.Z." >&2
	exit 1
fi

REPO="${REPO:-GiovanniDrago/wallhaven-client}"
DEST="${DEST:-/mnt/shared/debian/wallhaven-client}"
WORKFLOW="android-release-build.yml"
REPO_ROOT="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
DELIVER_SCRIPT="${REPO_ROOT}/scripts/deliver-to-shared.sh"
TAG_SCRIPT="${REPO_ROOT}/scripts/tag-release.sh"

if [[ ! -d "$DEST" ]] || ! command -v gh >/dev/null 2>&1; then
	echo "[apk-publish] Skipped: not the development VM (missing $DEST or gh)."
	exit 0
fi

if [[ -n "$(git status --porcelain)" ]]; then
	echo "[apk-publish] Refusing: the working tree is dirty. Commit or stash first." >&2
	exit 1
fi

BRANCH="$(git rev-parse --abbrev-ref HEAD)"
if [[ "$BRANCH" == "HEAD" || -z "$BRANCH" || "$BRANCH" == "main" ]]; then
	echo "[apk-publish] Refusing: run from the feature branch to publish." >&2
	exit 1
fi

echo "[apk-publish] Pushing ${BRANCH}..."
git push -u origin "$BRANCH"
HEAD_SHA="$(git rev-parse HEAD)"

TEST_CONCLUSION="$(gh run list --repo "$REPO" --workflow "test.yml" --branch "$BRANCH" --limit 20 \
	--json headSha,conclusion --jq --arg sha "$HEAD_SHA" \
	'[.[] | select(.headSha == $sha)][0].conclusion // empty')"
if [[ "$TEST_CONCLUSION" != "success" ]]; then
	echo "[apk-publish] Refusing: latest test workflow for ${HEAD_SHA} is '${TEST_CONCLUSION:-none}', not success." >&2
	exit 1
fi

echo "[apk-publish] Merging ${BRANCH} into main..."
git fetch origin --tags
git checkout main
if ! git pull --ff-only origin main; then
	echo "[apk-publish] Could not fast-forward main from origin; aborting." >&2
	exit 1
fi
git merge --no-ff "$BRANCH" -m "Merge ${BRANCH} into main"
git push origin main

echo "[apk-publish] Tagging release ${TAG}..."
if [[ ! -x "$TAG_SCRIPT" ]]; then
	echo "[apk-publish] Missing release script: $TAG_SCRIPT" >&2
	exit 1
fi
"$TAG_SCRIPT" "$TAG"
TAG_SHA="$(git rev-parse "${TAG}^{commit}")"

find_release_run() {
	gh run list --repo "$REPO" --workflow "$WORKFLOW" --limit 20 \
		--json databaseId,headSha \
		--jq --arg sha "$TAG_SHA" '[.[] | select(.headSha == $sha)] | .[0].databaseId // empty'
}

RUN_ID=""
for _ in $(seq 1 20); do
	RUN_ID="$(find_release_run)"
	[[ -n "$RUN_ID" ]] && break
	sleep 3
done
if [[ -z "$RUN_ID" ]]; then
	echo "[apk-publish] Could not find ${WORKFLOW} run for ${TAG_SHA}." >&2
	exit 1
fi

echo "[apk-publish] Watching official release run ${RUN_ID}..."
gh run watch "$RUN_ID" --repo "$REPO" --exit-status

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT
gh release download "$TAG" --repo "$REPO" \
	--pattern 'WallhavenClient-*.apk' --pattern 'WallhavenClient-*.apk.sha256' \
	--dir "$TMP_DIR" --clobber
APK="$(find "$TMP_DIR" -maxdepth 1 -name 'WallhavenClient-*.apk' ! -name 'WallhavenClient-latest.apk' | head -n1)"
if [[ -z "$APK" ]]; then
	echo "[apk-publish] No official APK found in release ${TAG}." >&2
	exit 1
fi

if [[ ! -x "$DELIVER_SCRIPT" ]]; then
	echo "[apk-publish] Missing deliver script: $DELIVER_SCRIPT" >&2
	exit 1
fi
"$DELIVER_SCRIPT" "$APK" --kind official

RELEASE_URL="$(gh release view "$TAG" --repo "$REPO" --json url --jq .url)"
echo "[apk-publish] Published ${TAG}: ${RELEASE_URL}"

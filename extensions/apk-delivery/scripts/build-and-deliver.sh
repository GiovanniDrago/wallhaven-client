#!/usr/bin/env bash
# Builds a test APK for the current branch in CI and delivers that exact run's artifact to the
# Debian shared folder. Official releases are handled separately by publish-release.sh.
set -euo pipefail

REPO="${REPO:-GiovanniDrago/wallhaven-client}"
WORKFLOW="${WORKFLOW:-test.yml}"
DEST="${DEST:-/mnt/shared/debian/wallhaven-client}"

REPO_ROOT="$(git rev-parse --show-toplevel 2>/dev/null || pwd)"
DELIVER_SCRIPT="${REPO_ROOT}/scripts/deliver-to-shared.sh"

if [[ ! -d "$DEST" ]] || ! command -v gh >/dev/null 2>&1; then
	echo "[apk-delivery] Skipped: not the development VM (missing $DEST or gh)."
	exit 0
fi

BRANCH="${1:-$(git rev-parse --abbrev-ref HEAD)}"
if [[ "$BRANCH" == "HEAD" || -z "$BRANCH" ]]; then
	echo "[apk-delivery] Refusing: could not determine the current branch." >&2
	exit 1
fi
if [[ "$BRANCH" == "main" ]]; then
	echo "[apk-delivery] Refusing: test builds are delivered from feature branches, not main." >&2
	exit 1
fi

if [[ -n "$(git status --porcelain)" ]]; then
	echo "[apk-delivery] Refusing: the working tree is dirty. Commit or stash first." >&2
	exit 1
fi

echo "[apk-delivery] Pushing ${BRANCH}..."
git push -u origin "$BRANCH"
HEAD_SHA="$(git rev-parse HEAD)"

find_run() {
	gh run list --repo "$REPO" --workflow "$WORKFLOW" --branch "$BRANCH" --limit 20 \
		--json databaseId,headSha \
		--jq --arg sha "$HEAD_SHA" '[.[] | select(.headSha == $sha)] | .[0].databaseId // empty'
}

RUN_ID=""
for _ in $(seq 1 10); do
	RUN_ID="$(find_run)"
	[[ -n "$RUN_ID" ]] && break
	sleep 3
done
if [[ -z "$RUN_ID" ]]; then
	echo "[apk-delivery] Dispatching ${WORKFLOW} on ${BRANCH}..."
	gh workflow run "$WORKFLOW" --repo "$REPO" --ref "$BRANCH"
	for _ in $(seq 1 20); do
		RUN_ID="$(find_run)"
		[[ -n "$RUN_ID" ]] && break
		sleep 3
	done
fi
if [[ -z "$RUN_ID" ]]; then
	echo "[apk-delivery] Could not find a CI run for ${HEAD_SHA}." >&2
	exit 1
fi

echo "[apk-delivery] Watching run ${RUN_ID}..."
gh run watch "$RUN_ID" --repo "$REPO" --exit-status

RUN_NUMBER="$(gh api "repos/${REPO}/actions/runs/${RUN_ID}" --jq .run_number)"
ARTIFACT="wallhaven-client-test-${RUN_NUMBER}"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

echo "[apk-delivery] Downloading artifact ${ARTIFACT} from run ${RUN_ID}..."
gh run download "$RUN_ID" --repo "$REPO" -n "$ARTIFACT" -D "$TMP_DIR"
APK="$(find "$TMP_DIR" -maxdepth 1 -name 'WallhavenClient-*.apk' ! -name 'WallhavenClient-latest.apk' | head -n1)"
if [[ -z "$APK" ]]; then
	echo "[apk-delivery] No test APK found in artifact ${ARTIFACT}." >&2
	exit 1
fi

if [[ ! -x "$DELIVER_SCRIPT" ]]; then
	echo "[apk-delivery] Missing deliver script: $DELIVER_SCRIPT" >&2
	exit 1
fi
"$DELIVER_SCRIPT" "$APK" --kind test

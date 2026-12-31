#!/usr/bin/env bash
# Bumps the Android version on main, commits it, pushes main, creates the annotated vX.Y.Z tag
# and pushes the tag. The tag triggers the official Android Publish Build workflow.
set -euo pipefail

if [[ $# -ne 1 ]]; then
	echo "Usage: $0 <vX.Y.Z>" >&2
	exit 1
fi

tag="$1"
if [[ "$tag" != v* ]]; then
	echo "tag must start with v (example: v0.7.0)" >&2
	exit 1
fi
version="${tag#v}"
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
	echo "Invalid tag '$tag'. Expected vX.Y.Z." >&2
	exit 1
fi
if [[ ! -f app/build.gradle.kts ]]; then
	echo "app/build.gradle.kts not found; run from the repository root." >&2
	exit 1
fi

branch="$(git rev-parse --abbrev-ref HEAD)"
if [[ "$branch" != "main" ]]; then
	echo "Release tags must be created from main (current: $branch)." >&2
	exit 1
fi

if [[ -n "$(git status --porcelain)" ]]; then
	echo "Working tree is dirty; commit or stash first." >&2
	exit 1
fi

if git rev-parse -q --verify "refs/tags/$tag" >/dev/null 2>&1; then
	echo "Tag $tag already exists locally." >&2
	exit 1
fi
if git ls-remote --tags origin "refs/tags/$tag" 2>/dev/null | grep -q .; then
	echo "Tag $tag already exists on origin." >&2
	exit 1
fi

git fetch origin --tags --quiet 2>/dev/null || true
latest_version="$(git tag --list 'v*' | sed 's/^v//' | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -V | tail -n1 || true)"
if [[ -n "$latest_version" ]]; then
	highest="$(printf '%s\n%s\n' "$version" "$latest_version" | sort -V | tail -n1)"
	if [[ "$version" == "$latest_version" || "$highest" != "$version" ]]; then
		echo "Tag $tag must be greater than the latest release v${latest_version}." >&2
		exit 1
	fi
fi

current_code="$(grep -oP 'versionCode = versionCodeOverride \?: \K[0-9]+' app/build.gradle.kts | head -n1)"
if [[ -z "$current_code" ]]; then
	echo "versionCode not found in app/build.gradle.kts" >&2
	exit 1
fi
new_code=$((current_code + 1))

sed -i -E "s/versionCode = versionCodeOverride \?: [0-9]+/versionCode = versionCodeOverride ?: ${new_code}/" app/build.gradle.kts
sed -i -E "s/versionName = versionNameOverride \?: \"[^\"]+\"/versionName = versionNameOverride ?: \"${version}\"/" app/build.gradle.kts

git add app/build.gradle.kts
git commit -m "release: ${tag} (versionCode ${new_code})"
git push origin main

git tag -a "$tag" -m "Release $tag"
git push origin "$tag"

echo "Released $tag with versionCode $new_code"

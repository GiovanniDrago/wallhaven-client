---
description: "Merge the validated feature into main, publish an official tag release and deliver its APK"
---

# Publish official release

Use this command only after the test build for the current feature branch is green and manual
validation is complete. It merges the feature branch into `main`, tags an official `vX.Y.Z`
release, waits for the `Android Publish Build` workflow and delivers the official APK to the Debian
shared folder.

## User Input

```text
$ARGUMENTS
```

If the input looks like a release tag (`vX.Y.Z` or `X.Y.Z`), use it as the candidate tag.

## Steps

1. Confirm with the user before any mutation (use the question tool when available):
   - feature branch to merge into `main`;
   - candidate release tag (default `v` + `versionName` from `app/build.gradle.kts`);
   - that the official release will be marked Latest and copied to
     `/mnt/shared/debian/wallhaven-client`.
   Do not proceed without explicit approval (AGENTS.md requires approval for commit, push, CI).

2. Normalize the candidate tag to `vX.Y.Z` and run from the repository root:

   ```bash
   .specify/extensions/apk-delivery/scripts/publish-release.sh <vX.Y.Z>
   ```

   The script:
   - requires a clean feature branch and a successful `Test` run for the current commit;
   - pushes the branch, fast-forwards `main` from `origin/main` and merges the feature branch;
   - runs `scripts/tag-release.sh <tag>`, which bumps `versionCode`/`versionName`, commits and pushes
     `main`, then creates and pushes the annotated tag;
   - waits for the `android-release-build.yml` run triggered by the tag;
   - downloads the official release APK for that exact tag, verifies package
     `com.takasu.wallhaven`, widget components, version and signing certificate, and copies it to
     `/mnt/shared/debian/wallhaven-client` replacing older shared APKs.

3. Report the merged branch, release tag/URL, delivered APK name, versionCode and SHA-256.
4. If any step fails after the merge or tag, report exactly what was pushed/tagged; do not roll back
   automatically.

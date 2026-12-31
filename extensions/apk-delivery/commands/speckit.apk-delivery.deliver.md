---
description: "Build a test APK on the current branch and deliver it to the shared folder"
---

# Deliver test APK to the shared folder

Build a signed **test** APK for the current feature branch in CI and copy that exact run's artifact
into the Debian shared folder so it can be installed from the phone. This never merges `main` and
never creates or modifies an official release.

## User Input

```text
$ARGUMENTS
```

## Steps

1. Determine the current branch:

   ```bash
   git rev-parse --abbrev-ref HEAD
   ```

2. Run the delivery script from the repository root:

   ```bash
   .specify/extensions/apk-delivery/scripts/build-and-deliver.sh
   ```

   - On the development VM it pushes the branch, waits for the `Test` workflow of the current
     commit (dispatching it if needed), downloads artifact `wallhaven-client-test-<run_number>`, and
     copies the APK to `/mnt/shared/debian/wallhaven-client` as a test build.
   - It also publishes the rolling pre-release `test-latest` from the workflow (never marked
     Latest, never touching official `v*` releases).
   - Off the VM (no `/mnt/shared/debian` or no `gh`) it prints a skip notice and exits 0.
   - If the working tree is dirty it stops: commit first.
   - Requires explicit user approval for push/CI in this repository (AGENTS.md).

3. Report the delivered test APK name, version, versionCode and SHA-256.

Official publication after tests and manual validation is a separate command:
`/speckit.apk-delivery.publish`.

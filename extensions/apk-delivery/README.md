# APK Delivery

Project-local Spec Kit extension for Wallhaven Client.

It adds two commands:

- `speckit.apk-delivery.deliver` — builds a signed **test** APK for the current feature branch in
  CI (`Test` workflow, artifact `wallhaven-client-test-<run_number>`, rolling pre-release
  `test-latest`) and copies that exact run's APK into `/mnt/shared/debian/wallhaven-client`.
- `speckit.apk-delivery.publish` — after tests and manual validation, merges the feature into
  `main`, tags `vX.Y.Z`, waits for `android-release-build.yml`, and copies the official release APK
  into `/mnt/shared/debian/wallhaven-client`.

Hooks:

- `after_implement` (optional, priority 20): runs `speckit.apk-delivery.deliver` for the test build.

Scripts:

- `scripts/build-and-deliver.sh` (test build → shared)
- `scripts/publish-release.sh` (merge main → tag → official release → shared)

Both are VM-gated: on machines without `/mnt/shared/debian` or `gh` they skip cleanly.

Install (already registered in this repo):

```bash
specify extension add --dev extensions/apk-delivery
```

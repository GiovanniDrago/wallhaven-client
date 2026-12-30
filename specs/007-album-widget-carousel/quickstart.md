# Quickstart Validation: Album Carousel Widget

This guide proves the feature end-to-end. It contains no implementation code; details live in
[spec.md](./spec.md), [plan.md](./plan.md), [data-model.md](./data-model.md) and
[contracts/widget-contracts.md](./contracts/widget-contracts.md).

## Prerequisites

- JDK 17. This VM has no Android SDK; the automated quality gate runs in CI via the `Test` workflow
  (locally when an SDK is available).
- For manual checks, install the debug APK delivered from CI on an Android device (API 26+).

## Automated Verification (quality gate)

```bash
./gradlew test assembleDebug
```

New JVM tests:

- `AlbumWidgetTest` — pure carousel state machine:
  - initial snapshot selects first available image, wraps next/previous, position stays valid;
  - overlay position `(index + 1)/total`;
  - single image keeps position and no timer;
  - timer due advances one step and sets `now + 30_000`;
  - placeholder resolution for missing album, empty album and no available images;
  - next alarm due time is the minimum non-null `nextAdvanceAtMs` (or none).
- `AlbumWidgetRepositoryTest` — builds snapshots from mocked album data, skips items whose cache
  status is not `CACHED` or whose file is missing, persists bind, swipe and tick updates, ignores
  unknown widget ids.
- `AlbumWidgetSchedulerTest` — alarm scheduled only when a rotating widget exists, with the earliest
  due time; cancellation when no timer remains.

Existing tests continue to pass, including album and theme suites.

## Manual Scenarios

### T1 — Place and configure a widget (US1, FR-001–FR-003, FR-020)

1. Create an album with at least two wallpapers and wait until their images are cached (or open the
   album online once).
2. Open the home screen widget picker, find the album carousel widget, add it.
3. The configuration screen lists existing albums with names and counts; select the album and
   confirm.
4. The widget appears with an image, album-name overlay and `1/N` position label.
5. Restart the app and reboot the device: the widget still points to the same album.

### T2 — Cancel/no-album configuration (FR-002)

1. Add the widget and cancel configuration: no widget is placed.
2. With no albums in the app, open the configuration screen: guidance says an album is needed and
   no widget can be placed.

### T3 — 30-second rotation and wrap (US2, FR-004–FR-007, FR-021, SC-001/SC-002)

1. With an album of at least 3 images, watch the widget on the active home screen.
2. Confirm the image advances in album order roughly every 30 seconds (within ±2s for most
   transitions) and the overlay position updates.
3. After the last image, confirm it wraps to the first (`1/N`).
4. Put the device in Doze/battery saver: delayed updates are acceptable; rotation resumes when active.
5. Use a single-image album: image stays fixed and no rotation occurs.

### T4 — Navigation and tap-to-open (US3, FR-008/FR-009)

1. On a launcher/host that can forward widget gestures as the documented swipe action, swipe
   left/right and confirm next/previous image and countdown restart.
2. On a standard launcher (no swipe delivery), confirm automatic rotation continues and tapping the
   widget opens the app on that album's detail screen.
3. From a cold start and with the app already open, tap the widget: the album detail screen opens.

### T5 — Placeholders and reconfigure (US4, FR-011–FR-013, FR-020)

1. Empty album: widget shows the empty-album placeholder with the album name.
2. Delete the album: widget shows the unavailable-album placeholder with a localized action; use it
   to choose another album and confirm the widget switches to it.
3. Remove an image from the album while the widget runs: the next update reflects the change and the
   removed image is skipped. If the widget was on a placeholder and images are added, leave/return
   to the app and confirm the widget recovers.
4. From the launcher's widget settings (reconfigurable), choose a different album and confirm the
   widget switches with the same 30-second behavior.

### T6 — Multiple widgets, resize, theme, offline (FR-010, FR-015, FR-016, FR-018, SC-007)

1. Place two widgets on different albums: both rotate independently with their own positions.
2. Resize a widget larger/smaller: image and overlay remain readable and bitmap stays sharp without
   errors.
3. Change app appearance mode/preset in Settings: after the next widget refresh the widget colors
   follow the active appearance settings.
4. Enable airplane mode: cached album images still display and rotate.

### T7 — Localization and accessibility (FR-017, SC-006)

1. Switch device language between English and Italian: widget label, configuration screen,
   placeholders and content descriptions are translated.

## Expected Outcomes

- Widget can be added, configured, reconfigured, remembered across restarts/reboots, and removed
  cleanly (last widget cancels the alarm).
- Active-device rotation approximates 30 seconds per image in album order with wrap and position
  overlay; single-image albums stay static.
- Standard launchers retain auto-rotation and tap-to-open; gesture-capable hosts can drive
  next/previous through the swipe action.
- Missing/empty/deleted/offline cases show localized non-blank placeholders; no network or API key
  is involved in widget rendering.

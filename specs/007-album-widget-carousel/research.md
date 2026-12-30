# Phase 0 Research: Album Carousel Widget

## Decision 1: Widget technology — native AppWidget + RemoteViews

**Decision**: Implement the widget with the platform `AppWidgetProvider` / `RemoteViews` APIs and
`AppWidgetManager`, not Jetpack Glance.

**Rationale**: The repository has no Glance dependency and the constitution requires keeping the
existing stack without unnecessary additions. Glance is also a wrapper over `RemoteViews` with the
same gesture restrictions and its own asynchronous update model, which complicates the 30-second
best-effort chain. Native RemoteViews gives direct control over layout, bitmap sizing, click
`PendingIntent`s and alarm-driven updates with zero new dependencies.

**Alternatives considered**:
- Jetpack Glance: adds a new dependency and still cannot deliver horizontal swipes or guaranteed
  30-second updates; rejected.
- In-app Compose widget: contradicts the clarification that "widget" means a home screen widget;
  rejected.

## Decision 2: 30-second update scheduling — single best-effort AlarmManager chain

**Decision**: Keep a single `AlarmManager` alarm for the earliest `nextAdvanceAt` across all widget
bindings. Each tick advances every binding whose due time has passed, persists the new position and
the next due time (`now + 30_000 ms`), updates the affected widgets, then schedules the next alarm
for the new earliest due time. Use `ELAPSED_REALTIME` with `setAndAllowWhileIdle` (no wake-up while
the screen is off). Do not declare exact-alarm permissions and do not start a foreground service.
Reschedule when widgets are added, resized, reconfigured, swiped or updated from the app; cancel when
no widget remains. Rely on the system widget rebind after reboot (`onUpdate` / `onRestored`).

**Rationale**: The spec was clarified as best-effort 30 seconds with no persistent notification.
`updatePeriodMillis` has a 30-minute floor and WorkManager a 15-minute periodic floor, so neither can
drive a 30-second rotation. A self-rescheduling inexact/in-idle alarm is the only battery-friendly
mechanism that works without the user-granted "Alarms & reminders" special access. One chain for all
widgets avoids alarm proliferation and lets the earliest due widget wake the process once.

**Alternatives considered**:
- `setExactAndAllowWhileIdle`: requires `SCHEDULE_EXACT_ALARM`/`USE_EXACT_ALARM`, denied by default
  on modern Android and explicitly excluded by the "no new permissions" assumption and the user's
  best-effort choice; rejected.
- WorkManager periodic work: 15-minute minimum, too coarse; rejected.
- Foreground service: rejected by clarification (no persistent notification) and battery cost.
- `Handler.postDelayed`: dies with the app process, works only while the app is alive; rejected.
- `updatePeriodMillis`: 30-minute minimum; rejected.

**Known limitation**: In Doze/battery-saver or after a force-stop, Android may delay or suppress
alarms; rotation resumes when the system allows the next scheduled or triggered update. This is
accepted by the spec assumptions and SC-001 measures active-device behavior. The widget must still
re-render immediately on user tap, swipe action, resize, configuration, app start/stop or system
widget update.

## Decision 3: Manual navigation and the horizontal swipe platform constraint

**Decision**: Expose next/previous transitions through a dedicated broadcast action receiver
(`dev.giovannidrago.wallhaven.widget.ACTION_SWIPE` with widget id and direction, validated against
existing configured widgets; unknown ids ignored). A gesture-capable launcher/host can deliver a
swipe as that explicit action. Standard launchers, whose widgets only receive clicks and vertical
collection scrolls, continue with automatic rotation and tap-to-open as required by FR-008's
fallback.

**Rationale**: The Android platform limits widget gestures: horizontal swipes belong to home-screen
paging and `RemoteViews` provides no touch/onTouch listeners or horizontal scroll container.
`RemoteViews` supports only clickable elements and collection scroll containers (ListView, GridView,
StackView), none of which expose arbitrary swipe events. The spec was clarified to swipe where the
launcher supports it and to keep automatic rotation and tap-to-open elsewhere. The action receiver
implements the direction semantics, timer reset and tests without inventing tap zones (which the
user explicitly did not choose in clarification).

**Alternatives considered**:
- Tap-left/tap-right zones: rejected in clarification (option B chosen over tap zones).
- `ViewFlipper`/`AdapterViewFlipper` auto-flip: handles animation/auto-advance but has no user swipe
  callback; also unnecessary because bitmap updates already change the frame; rejected as the
  primary navigation mechanism.
- `HorizontalScrollView`/RecyclerView/custom view: not supported by RemoteViews; rejected.
- New `AppWidgetEvent` click/scroll reporting (API 36.1): reports clicked/scrolled tags, not
  horizontal swipes; rejected.

## Decision 4: Local image rendering and bitmap sizing

**Decision**: On each render, query `AlbumDao.albumItems(albumId)` through `AlbumRepository`/the
widget repository, keep only items with `cacheStatus == CACHED`, a non-blank `localPath` and an
existing file. Decode the selected image off the main thread with `BitmapFactory` bounds sampling
(`inSampleSize`) and scale it to a bounded size derived from widget options (`minWidth`/`minHeight`
in dp, converted to px), then set it with `RemoteViews.setImageViewBitmap`. Cap the longest side and
use a compact bitmap config so the parcelled RemoteViews stays safely below the binder transaction
limit. Missing or undecodable images are skipped; if none can be shown, render the unavailable-image
placeholder.

**Rationale**: App widget views render in the launcher process, so app-private files cannot be read
directly by the host without URI permission grants. Sending a downscaled bitmap avoids FileProvider
grant plumbing, works offline and prevents `TransactionTooLargeException` from full-resolution
wallpapers. Full-resolution files stay untouched in the existing album cache.

**Alternatives considered**:
- FileProvider `setImageViewUri` plus per-host URI grants: requires finding/granting to arbitrary
  host packages and extra provider configuration; rejected for reliability.
- Decoding full-resolution bitmaps into RemoteViews: risks binder limit and memory spikes; rejected.
- Coil/network loading: offline requirement and no network allowed; rejected.

## Decision 5: Widget binding persistence

**Decision**: Store widget bindings in the existing Preferences DataStore under one JSON-encoded
key (`album_widget_configs`) managed by a new `WidgetPreferences` class. Each binding stores
`appWidgetId`, `albumId`, `position` and `nextAdvanceAt`. Updates are atomic DataStore edits.
`onDeleted` removes bindings and reschedules; `onRestored` remaps ids; corrupt or unknown stored
entries are ignored without crashing.

**Rationale**: DataStore is already wired into Hilt and is the project's preference store for
non-wallpaper settings. A JSON value keeps the key count bounded and avoids a Room migration for
data that is UI configuration; Room remains the source of truth for albums and wallpapers.

**Alternatives considered**:
- New Room table: requires schema version bump/migration for transient widget UI state; rejected.
- SharedPreferences: not the existing preference stack; rejected.
- In-memory state: lost on process death/reboot, violating FR-003; rejected.

## Decision 6: Theme colors and localization for RemoteViews

**Decision**: Resolve the active theme through `ThemePreferences.settings` plus the system
`uiMode` (for `SYSTEM`) and the existing `lightPreset`/`darkPreset` helpers. Map the preset's
Material 3 roles to widget colors: `surface`/`surfaceContainer` for placeholder background and
overlay scrim, `onSurface`/`onSurfaceVariant` for text, `primary` for accent; call RemoteViews
color setters (`setTextColor`, `setInt(..., "setBackgroundColor", ...)`) at render time. Widget
strings and content descriptions come from `values/` and `values-it/`, using existing plurals-style
strings where suitable and new widget-specific strings elsewhere.

**Rationale**: RemoteViews cannot inherit Compose `MaterialTheme`, so colors must be applied
explicitly. Reusing the persisted presets keeps FR-018 and the localization principle satisfied
without hardcoded palette values; the semi-opaque theme surface overlay keeps text readable over
arbitrary wallpaper images.

**Alternatives considered**:
- Fixed black/white overlay colors: violates FR-018 (must follow appearance settings); rejected.
- Bitmap-composited overlay: extra CPU/memory and not needed when a translucent background + text
  view is supported; rejected.

## Decision 7: Tap-to-open album and configuration flow

**Decision**: The widget's main click `PendingIntent` opens `MainActivity` with an album-id extra
(`EXTRA_OPEN_ALBUM_ID`); `MainActivity` uses `singleTop` and handles both `onCreate` and
`onNewIntent`, passing the album id to `MainScreen`, which navigates to the existing
`AlbumDetailRoute`. Widget configuration uses a manifest-declared `ComponentActivity` referenced by
`android:configure`, launched with `EXTRA_APPWIDGET_ID`; it lists albums from the repository and on
confirmation persists the binding, returns `RESULT_OK` with the widget id and triggers a render. The
provider declares `widgetFeatures="reconfigurable"` so launchers can reopen the same activity for an
existing widget; the unavailable-album placeholder launches it with the existing widget id. Cancel
returns `RESULT_CANCELED` and places/leaves the widget unchanged.

**Rationale**: Reuses the existing album detail screen and album data. `singleTop` + intent extra is
simpler and less fragile than adding a deep-link URI grammar, and works for both cold and warm app
starts. A standard AppWidget configuration activity is the documented way to bind an album at
placement and to satisfy launcher reconfiguration.

**Alternatives considered**:
- Deep link URI navigation: works but adds manifest intent filters and URI encoding concerns for
  album ids; rejected in favor of an explicit extra.
- Reconfiguring through an in-app settings list of widgets: not chosen in clarification (option A
  was chosen); rejected.

## Decision 8: Reflecting album changes and widget lifecycle

**Decision**: Always re-read the album and its cached items on every render/tick, so additions,
removals and reordering appear on the next image/tick without reconfiguration. Also trigger a
refresh of all widgets from `MainActivity` `onStart`/`onStop` (when the user returns from album
editing) and on configuration/action/provider callbacks. Request update for only the affected widget
or all widgets as needed; after each update recompute the single alarm.

**Rationale**: Covers FR-014 even when a widget is stuck on a placeholder (no rotation timer) and the
user adds images to the album: leaving/returning to the app refreshes it. Re-reading on every tick
makes stale data self-healing after any background delay.

**Alternatives considered**:
- Wiring update calls into every album mutation ViewModel: easy to miss a call site; rejected in
  favor of lifecycle + tick refresh.
- Observing Room flows from the widget process forever: process is not guaranteed alive; rejected.

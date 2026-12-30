# Implementation Plan: Album Carousel Widget

**Branch**: `007-album-widget-carousel` | **Date**: `2026-12-30` | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/007-album-widget-carousel/spec.md`

## Summary

Add an Android home screen widget that shows one locally cached image from a user-chosen album as a
full-bleed carousel with a subtle album-name and position overlay. The image advances every 30
seconds on a best-effort schedule, wraps in album order, skips locally unavailable images, and shows
localized placeholders for empty, missing or unavailable albums. A configuration activity lets the
user pick the album on placement and via the launcher's reconfiguration entry; tapping the widget
opens that album in the app.

Implementation uses native AppWidget APIs (`AppWidgetProvider` + `RemoteViews`) with no new Gradle
dependencies, no new permissions, no foreground service and no persistent notification. Widget
bindings and carousel positions are persisted in DataStore; albums and local image paths are read
from the existing Room tables and app-private album cache. A single `AlarmManager` chain targets the
earliest due widget and reschedules itself, accepting Android's background delays. Manual next/previous
actions are exposed as a documented broadcast contract for launchers/hosts that can forward gestures;
standard `RemoteViews` widgets cannot receive horizontal swipe gestures, so those launchers keep
automatic rotation and tap-to-open as specified by FR-008.

## Technical Context

**Language/Version**: Kotlin 2.4.10, JVM 17

**Primary Dependencies**: Android AppWidget (`AppWidgetProvider`, `RemoteViews`, `AppWidgetManager`),
`AlarmManager`, Hilt, Room, AndroidX DataStore, kotlinx.serialization, Compose Material 3 (configuration
screen only). No new Gradle dependencies.

**Storage**: DataStore Preferences (new key `album_widget_configs` with a JSON list/map of widget
bindings). Existing Room tables `albums`, `album_entries`, `album_images`, `wallpapers` and app-private
`filesDir/album_images/*` files (read-only for this feature). No Room schema change.

**Testing**: JVM unit tests (JUnit4, MockK, kotlinx-coroutines-test) for the pure carousel state
machine, placeholder resolution, position/timer scheduling, repository refresh and widget preferences.
Quality gate `./gradlew test assembleDebug` in CI; no instrumented tests.

**Target Platform**: Android, minSdk 26, targetSdk/compileSdk 37

**Performance Goals**: render a widget update within ~300 ms of a trigger; decode at most one
downscaled bitmap per widget update; cap bitmap dimensions to stay well below the RemoteViews
binder limit; one alarm for all widgets instead of one per widget.

**Constraints**: best-effort 30-second cadence; no new permissions, no exact-alarm permission, no
foreground service, no persistent notification; fully offline; images only from the album cache;
theme colors from the existing presets; EN/IT strings; no credentials or network requests; standard
`RemoteViews` cannot receive horizontal swipes.

**Scale/Scope**: multiple widgets per device; dozens of widget bindings; albums with hundreds of
images; configuration screen plus widget provider, action receiver, renderer, scheduler, repository,
preferences and tests.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle | Gate | Status |
|-----------|------|--------|
| I. Layered Architecture & Dependency Direction | Pure models and transition rules in `domain/`; DataStore and Room reads in `data/prefs` and `data/repository`; widget provider, renderer, config screen and ViewModel in `ui/widget/`; Android components are Hilt `@AndroidEntryPoint`; no manual service locators or DAO access from UI. | PASS |
| II. Room as Single Source of Truth (Offline-First & Paging) | Album membership and image metadata are read from existing Room DAOs, image bytes from the existing local album cache; no wallpaper writes, no paging change, fully offline. Widget configuration is UI preference data in DataStore. | PASS |
| III. Secrets & Privacy by Default | No API key access, no network, no credentials in widget state; only album ids, positions and timestamps are persisted. | PASS |
| IV. Localization Completeness | Widget name/description, configuration screen, placeholders and content descriptions are added to both `values/` and `values-it/`. | PASS |
| V. Verification & Quality Gate | Domain carousel/scheduling rules, placeholder state and repository/preferences behavior are JVM-tested; CI runs the quality gate. | PASS |

No violations. Complexity Tracking is not required.

**Post-Design Re-Check (after Phase 1)**: Still PASS. The design keeps pure logic in `domain/`,
persistence in `data/`, presentation/platform integration in `ui/widget/`, uses Hilt for providers,
activities and receivers, reads only local Room data, exposes no secrets or network, localizes all
strings and keeps the feature testable on the JVM.

## Project Structure

### Documentation (this feature)

```text
specs/007-album-widget-carousel/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── contracts/
│   └── widget-contracts.md
└── checklists/
    └── requirements.md
```

### Source Code (repository root)

```text
app/src/main/java/dev/giovannidrago/wallhaven/
├── domain/
│   └── AlbumWidget.kt                    # NEW: constants, models, pure carousel/schedule logic
├── data/
│   ├── prefs/WidgetPreferences.kt        # NEW: DataStore persistence of widget bindings
│   ├── repository/AlbumRepository.kt     # UPDATE: album-with-cached-images query for widgets
│   └── repository/AlbumWidgetRepository.kt # NEW: merges config + album + local images -> snapshot
├── ui/
│   ├── MainScreen.kt                     # UPDATE: open album detail from widget intent
│   ├── widget/
│   │   ├── AlbumWidgetProvider.kt        # NEW: AppWidgetProvider lifecycle callbacks
│   │   ├── AlbumWidgetActionReceiver.kt  # NEW: next/previous gesture actions
│   │   ├── AlbumWidgetController.kt      # NEW: update/render/schedule orchestration
│   │   ├── AlbumWidgetScheduler.kt       # NEW: single AlarmManager chain
│   │   ├── AlbumWidgetRenderer.kt        # NEW: RemoteViews + downscaled bitmap + theme colors
│   │   ├── AlbumWidgetConfigActivity.kt  # NEW: album picker/reconfiguration activity
│   │   ├── WidgetConfigViewModel.kt      # NEW: albums + bind/reconfigure actions
│   │   └── WidgetConfigScreen.kt         # NEW: Compose picker UI
│   └── theme/ThemePresets.kt             # (read-only) resolves active light/dark preset
├── MainActivity.kt                       # UPDATE: widget intent extra, refresh widgets on start/stop
└── di/AppModule.kt                       # no change expected (existing bindings suffice)

app/src/main/AndroidManifest.xml          # UPDATE: widget receiver, action receiver, config activity
app/src/main/res/xml/album_widget_info.xml # NEW: AppWidgetProviderInfo
app/src/main/res/layout/album_widget.xml  # NEW: RemoteViews layout
app/src/main/res/layout/album_widget_preview.xml # NEW: widget picker preview (optional)
app/src/main/res/values/strings.xml       # UPDATE: EN widget strings
app/src/main/res/values-it/strings.xml    # UPDATE: matching IT widget strings

app/src/test/java/dev/giovannidrago/wallhaven/
├── AlbumWidgetTest.kt                    # NEW: pure carousel, placeholder, schedule logic
├── AlbumWidgetRepositoryTest.kt          # NEW: snapshot resolution + binding persistence calls
└── AlbumWidgetSchedulerTest.kt           # NEW: earliest due time / alarm decision logic
```

**Structure Decision**: Single Android application module. Native AppWidget components live in
`ui/widget/` because they render and configure the widget surface; all Android entry points are Hilt
`@AndroidEntryPoint` components. Pure state transitions and scheduling decisions live in `domain/` so
they are JVM-testable without Android; `AlbumWidgetRepository` owns the read model combining
DataStore configuration with Room album data and local image files. No new dependency or Room schema
change is needed.

## Complexity Tracking

No constitution violations; this section is intentionally empty.

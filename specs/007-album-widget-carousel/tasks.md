---

description: "Task list for Album Carousel Widget"
---

# Tasks: Album Carousel Widget

**Input**: Design documents from `/specs/007-album-widget-carousel/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/widget-contracts.md, quickstart.md

**Tests**: Included. Constitution Principle V requires JVM unit tests, so the pure carousel/scheduling
state machine, widget preferences and repository resolution are covered by unit tests.

**Organization**: Foundational domain/persistence/read-model work is shared; each user story adds an
independently testable slice of the widget. No new Gradle dependencies or permissions.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- **[Story]**: User story label (US1, US2, US3, US4) on user-story phase tasks only
- Every task includes an exact file path

## Path Conventions

Single Android application module: app code under
`app/src/main/java/dev/giovannidrago/wallhaven/`, tests under
`app/src/test/java/dev/giovannidrago/wallhaven/`, resources under `app/src/main/res/`.

---

## Phase 1: Setup (Shared Infrastructure)

- [x] T001 [P] Add English widget strings to `app/src/main/res/values/strings.xml`: widget label and description, configuration title/no-albums guidance/confirm/cancel, overlay position format `%1$d/%2$d`, empty-album/missing-album/images-unavailable placeholder messages, choose-another-album action, and content descriptions for the widget image and placeholder action
- [x] T002 [P] Add the same keys with Italian translations to `app/src/main/res/values-it/strings.xml`
- [x] T003 Verify no new Gradle dependencies or Android permissions are needed: keep `app/build.gradle.kts`, `gradle/libs.versions.toml` and `uses-permission` entries in `app/src/main/AndroidManifest.xml` unchanged (native AppWidget, AlarmManager, DataStore already available)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Domain model, pure transitions, widget preference persistence and the read model shared
by every story.

**⚠️ CRITICAL**: No user story work can begin until this phase is complete.

- [x] T004 Create `app/src/main/java/dev/giovannidrago/wallhaven/domain/AlbumWidget.kt` with constant `WIDGET_ROTATION_INTERVAL_MS = 30_000L`, `WidgetDirection` (`NEXT`, `PREVIOUS`), `WidgetPlaceholder` (`NONE`, `ALBUM_MISSING`, `EMPTY_ALBUM`, `IMAGES_UNAVAILABLE`), `WidgetImage(wallpaperId, localPath)`, `WidgetAlbum(id, name, images)`, `WidgetConfig(appWidgetId: Int, albumId: String, position: Int, nextAdvanceAtMs: Long?)`, `WidgetSnapshot(config, albumName, image, position, imageCount, placeholder)` and an overlay-position helper `(position + 1)/imageCount`
- [x] T005 Implement the pure transition rules in `app/src/main/java/dev/giovannidrago/wallhaven/domain/AlbumWidget.kt` (same file as T004, run sequentially): initial snapshot selects position clamped into `0 until imageCount` (missing album → `ALBUM_MISSING`, zero images → `EMPTY_ALBUM`, otherwise show image with `nextAdvanceAtMs = null` until scheduled); next/previous wrap modulo `imageCount`; timer advance when `now >= nextAdvanceAtMs` and `imageCount >= 2` moves one step and sets `nextAdvanceAtMs = now + 30_000`; single image and placeholders set `nextAdvanceAtMs = null`; next alarm due time is the minimum non-null `nextAdvanceAtMs` across configs (none when all null)
- [x] T006 [P] Create `app/src/main/java/dev/giovannidrago/wallhaven/data/prefs/WidgetPreferences.kt` persisting a JSON-encoded list of `WidgetConfig` in the existing DataStore under key `album_widget_configs`, with `observeConfigs(): Flow<List<WidgetConfig>>`, `configs()`, `bind(appWidgetId, albumId)` (resets position to 0 and timer to null), `setPosition(appWidgetId, position, nextAdvanceAtMs)`, `remove(appWidgetIds)`, `remap(oldIds, newIds)`; empty default, corrupt/unknown stored JSON decodes to an empty list without crashing, all updates atomic
- [x] T007 [P] Update `app/src/main/java/dev/giovannidrago/wallhaven/data/repository/AlbumRepository.kt` with `suspend fun albumForWidget(albumId: String): WidgetAlbum?` reading `AlbumDao.findAlbum` and ordered `AlbumDao.albumItems(albumId)`, keeping only items with `cacheStatus == AlbumImageCache.STATUS_CACHED`, a non-blank `localPath` and an existing local `File`, returning `null` when the album does not exist
- [x] T008 Create `app/src/main/java/dev/giovannidrago/wallhaven/data/repository/AlbumWidgetRepository.kt` with `configs()`, `observeConfigs()`, `bind(appWidgetId, albumId)`, `remove`, `remap`, `albumsForPicker()` (existing album summaries) and `snapshot(config, nowMs)` building a `WidgetSnapshot` from `AlbumRepository.albumForWidget` + pure domain rules
- [x] T009 [P] Create `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetTest.kt` covering initial snapshot/clamping, wrap of next/previous, overlay position format and single-image no-timer rule
- [x] T010 [P] Create `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetRepositoryTest.kt` covering bind/reconfigure resetting position, snapshot with cached image, missing album/cache files yielding placeholders, and picker album list

**Checkpoint**: Domain, preferences and read model ready; all stories can proceed.

---

## Phase 3: User Story 1 - Place a widget bound to an album (Priority: P1) 🎯 MVP

**Goal**: A home screen widget can be added, bound to an existing album through a picker, shows the
album's first cached image with album-name/position overlay, remembers the album across restarts and
can be reconfigured from the launcher.

**Independent Test**: Add the widget, choose an album, confirm the tile shows an image with overlay;
restart/reboot and reconfirm the album; cancel the picker and confirm no widget is placed.

- [x] T011 [US1] Create `app/src/main/res/xml/album_widget_info.xml`, `app/src/main/res/layout/album_widget.xml` and `app/src/main/res/layout/album_widget_preview.xml`: metadata with `updatePeriodMillis="0"`, `configure` pointing to `.ui.widget.AlbumWidgetConfigActivity`, `widgetFeatures="reconfigurable"`, `widgetCategory="home_screen"`, resizable min sizes and localized description; layout IDs `widget_image` (full-bleed center-crop ImageView), `widget_overlay`, `widget_album_name`, `widget_position`, `widget_placeholder`, `widget_placeholder_action`
- [x] T012 [P] [US1] Update `app/src/main/AndroidManifest.xml` with the `AlbumWidgetProvider` receiver (`android:exported="false"`, `APPWIDGET_UPDATE` intent filter, `android.appwidget.provider` metadata pointing to `@xml/album_widget_info`) and `AlbumWidgetConfigActivity` (`android:exported="true"`, `android.appwidget.action.APPWIDGET_CONFIGURE` intent filter); do not add permissions
- [x] T013 [P] [US1] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/WidgetConfigViewModel.kt` (`@HiltViewModel`) exposing albums from `AlbumWidgetRepository.albumsForPicker()`, selected album state, no-album state and `confirm(appWidgetId, albumId)` / cancel handling via the repository
- [x] T014 [US1] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/WidgetConfigScreen.kt` Compose album picker: localized title, selectable album rows with name and item count, confirm/cancel actions, localized guidance when no albums exist; uses only string resources
- [x] T015 [US1] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetConfigActivity.kt` (`@AndroidEntryPoint` ComponentActivity): read `AppWidgetManager.EXTRA_APPWIDGET_ID`, host `WidgetConfigScreen`, bind album on confirm, set `RESULT_OK` with `EXTRA_APPWIDGET_ID` and trigger a widget update, set `RESULT_CANCELED` and finish on cancel/invalid/missing id; support reconfiguring an existing widget without changing its binding on cancel
- [x] T016 [P] [US1] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetRenderer.kt`: build `RemoteViews` from `WidgetSnapshot`; full-bleed image with center-crop, overlay album name and position label; resolve active theme via `ThemePreferences.settings` + system `uiMode` for `SYSTEM` + `lightPreset`/`darkPreset` and apply `surface`/`surfaceContainer`, `onSurface`/`onSurfaceVariant`, `primary` with RemoteViews color setters; decode local image off-main with `inSampleSize`/scaling capped at 512 px longest side in `RGB_565`; set content descriptions; set click `PendingIntent` to `MainActivity` with `EXTRA_OPEN_ALBUM_ID` and unique request code per widget id
- [x] T017 [US1] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetController.kt` (`@Singleton`) with `updateWidgets(ids)`, `updateAll()`, `onDeleted(ids)`, `onDisabled()`, `onRestored(oldIds, newIds)`: load configs, build snapshots via `AlbumWidgetRepository`, render via `AlbumWidgetRenderer`, call `AppWidgetManager.updateAppWidget`, remove configs on delete and remap on restore (scheduling is added in US2)
- [x] T018 [US1] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetProvider.kt` (`@AndroidEntryPoint` `AppWidgetProvider`): override `onUpdate`, `onDeleted`, `onDisabled`, `onRestored`, `onAppWidgetOptionsChanged`; use `goAsync()` and the injected `@ApplicationScope` coroutine scope to run the controller and finish the pending result; no static service locator

**Checkpoint**: US1 is fully functional and independently testable (MVP).

---

## Phase 4: User Story 2 - Carousel advances every 30 seconds (Priority: P1)

**Goal**: The widget automatically advances to the next cached image in album order every 30 seconds
on a best-effort schedule, wraps after the last image, and stays static for single-image albums.

**Independent Test**: Place a widget on an album with at least three images on an active device and
confirm it advances in order about every 30 seconds, updates the position overlay, wraps to the
first image, and does not rotate for a one-image album; verify it still updates with the app closed.

- [x] T019 [US2] Update `app/src/main/java/dev/giovannidrago/wallhaven/data/repository/AlbumWidgetRepository.kt` with `tick(nowMs): List<Int>`: advance every config whose non-null `nextAdvanceAtMs <= nowMs` and `snapshot.imageCount >= 2` to the next image, set `nextAdvanceAtMs = nowMs + 30_000`, normalize position/timer for single-image and placeholder snapshots (timer `null`), persist via `WidgetPreferences`, and return affected widget ids
- [x] T020 [P] [US2] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetScheduler.kt`: single `AlarmManager` chain using `setAndAllowWhileIdle(ELAPSED_REALTIME, earliestDueAt, pendingIntent)` to the explicit `AlbumWidgetProvider` `ACTION_TICK` broadcast; compute the minimum non-null `nextAdvanceAtMs` across configs; cancel the alarm when none remains; no exact-alarm permission, no foreground service, no persistent notification
- [x] T021 [US2] Update `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetController.kt` to set each widget's timer from its available image count (at least two → `now + 30_000` when not due, one image/placeholder → `null`), call `AlbumWidgetScheduler.reschedule(configs)` after every render/delete/restore, and add `handleTick(nowMs)` calling `AlbumWidgetRepository.tick`, re-rendering affected ids and rescheduling
- [x] T022 [US2] Update `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetProvider.kt` to handle the explicit `ACTION_TICK` broadcast (override `onReceive` or dispatch custom action) by invoking `AlbumWidgetController.handleTick` with `goAsync()` and the injected application scope
- [x] T023 [P] [US2] Extend `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetTest.kt` for timer boundaries (`now < nextAdvanceAtMs`, `now == nextAdvanceAtMs`, `now > nextAdvanceAtMs`), wrap before/after the last image, single-image `null` timer and earliest next alarm due time
- [x] T024 [P] [US2] Extend `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetRepositoryTest.kt` for `tick` advancing only due rotating widgets, persisting `now + 30_000`, handling multiple widgets with different due times and normalizing single-image timers to `null`

**Checkpoint**: US1 and US2 both work; the carousel rotates and wraps independently of the app UI.

---

## Phase 5: User Story 3 - Navigate and open the album from the widget (Priority: P2)

**Goal**: Where the launcher supports forwarding widget gestures, swiping left/right moves to the
next/previous image and restarts the 30-second countdown; tapping the widget opens the app on the
selected album detail screen. Standard launchers keep auto-rotation and tap-to-open.

**Independent Test**: Tap the widget cold and warm and confirm `AlbumDetailRoute(albumId)` opens; send
the documented swipe action for next/previous and confirm image change, wrap and timer restart;
unknown widget ids/directions are ignored.

- [x] T025 [US3] Update `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetRenderer.kt` click intent wiring, `app/src/main/java/dev/giovannidrago/wallhaven/MainActivity.kt`, `app/src/main/java/dev/giovannidrago/wallhaven/ui/MainScreen.kt` and `app/src/main/AndroidManifest.xml`: set `MainActivity` `launchMode="singleTop"`, read/clear `EXTRA_OPEN_ALBUM_ID` in `onCreate` and `onNewIntent`, expose it to `MainScreen`, and navigate to the existing `AlbumDetailRoute(albumId)`
- [x] T026 [US3] Update `app/src/main/java/dev/giovannidrago/wallhaven/data/repository/AlbumWidgetRepository.kt` with `swipe(appWidgetId, direction, nowMs)`: validate the widget id exists (unknown ignored), apply next/previous wrap via pure rules, restart the countdown (`nextAdvanceAtMs = nowMs + 30_000` when at least two images, otherwise `null`), persist and return the affected config
- [x] T027 [US3] Update `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetController.kt` with `handleSwipe(appWidgetId, direction)` calling the repository swipe, re-rendering that widget and rescheduling the alarm; unknown ids are no-ops
- [x] T028 [US3] Create `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetActionReceiver.kt` (`@AndroidEntryPoint` BroadcastReceiver) handling `dev.giovannidrago.wallhaven.widget.ACTION_SWIPE` with required `EXTRA_APPWIDGET_ID` and `EXTRA_DIRECTION` (`NEXT`/`PREVIOUS`), using `goAsync()` + injected application scope and the controller; declare the receiver in `app/src/main/AndroidManifest.xml` (`android:exported="true"`, action intent filter); ignore unknown ids/directions
- [x] T029 [P] [US3] Extend `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetTest.kt` for swipe next/previous wrap and timer restart behavior (including single-image cases)
- [x] T030 [P] [US3] Extend `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetRepositoryTest.kt` for swipe persistence, countdown restart and unknown widget-id no-op

**Checkpoint**: US1–US3 work; tapping opens the album and gesture-capable hosts can drive swipe.

---

## Phase 6: User Story 4 - Graceful behavior for empty, changed or unavailable albums (Priority: P3)

**Goal**: Empty, deleted or offline-unavailable albums show clear localized placeholders instead of
blank tiles; deleted albums can be reconfigured; album content changes are reflected; multiple
widgets and resizes behave correctly; removed widgets clean up.

**Independent Test**: Point a widget at an empty album, delete its album, remove cached files, add or
remove album images, place two widgets, resize, and delete all widgets; confirm placeholders, recovery,
independent positions and cleanup/cancelled alarm.

- [x] T031 [US4] Update `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetRenderer.kt` placeholder rendering: non-blank themed tile, hidden image/overlay, localized `EMPTY_ALBUM` with album name, `IMAGES_UNAVAILABLE`, and `ALBUM_MISSING` with a localized "choose album" action `PendingIntent` to `AlbumWidgetConfigActivity` for the same widget id; keep content descriptions localized
- [x] T032 [US4] Update `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetController.kt` and `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/AlbumWidgetProvider.kt` for independent multi-widget state, re-reading album contents on every refresh (so added/removed/reordered images and recover from placeholders are reflected), resize re-render via `onAppWidgetOptionsChanged`, position normalization when albums shrink, `onDeleted` config cleanup + reschedule, `onRestored` remap and `onDisabled` full cleanup/alarm cancel
- [x] T033 [US4] Update `app/src/main/java/dev/giovannidrago/wallhaven/MainActivity.kt` to call `AlbumWidgetController.refreshAll()` / `updateAll()` in `onStart` and `onStop` so album edits and cache changes appear when returning to the home screen
- [x] T034 [P] [US4] Extend `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetTest.kt` for placeholder resolution (`ALBUM_MISSING`, `EMPTY_ALBUM`, `IMAGES_UNAVAILABLE`), placeholder timers `null`, and position normalization for shrunk albums
- [x] T035 [P] [US4] Extend `app/src/test/java/dev/giovannidrago/wallhaven/AlbumWidgetRepositoryTest.kt` for deleted album placeholder, missing local file skipped, album content change reflected on next snapshot, multiple widgets independence, delete/remap cleanup and reschedule due-time data

**Checkpoint**: All user stories are independently functional.

---

## Phase 7: Polish & Cross-Cutting Concerns

- [x] T036 Audit localization parity: every key added to `app/src/main/res/values/strings.xml` exists in `app/src/main/res/values-it/strings.xml`, and `app/src/main/java/dev/giovannidrago/wallhaven/ui/widget/*.kt` contains no hardcoded user-visible text; fix any gaps
- [x] T037 Audit security, privacy and style: confirm no new `uses-permission` entries in `app/src/main/AndroidManifest.xml`, no API-key/network access in `app/src/main/java/dev/giovannidrago/wallhaven/data/repository/AlbumWidgetRepository.kt` and `ui/widget/*.kt`, and tabs/LF/final newline per `.editorconfig`; fix any issues
- [ ] T038 Validate `specs/007-album-widget-carousel/quickstart.md` scenarios and run the quality gate (`./gradlew test assembleDebug`) in CI **only after explicit user approval** (no local Android SDK); fix any failures in the affected files

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies.
- **Foundational (Phase 2)**: Depends on Setup; blocks all user stories.
- **US1 (Phase 3)**: Depends on Foundational.
- **US2 (Phase 4)**: Depends on Foundational and builds on the US1 provider/controller/renderer.
- **US3 (Phase 5)**: Depends on Foundational and US1/US2 (uses controller/renderer and album detail route).
- **US4 (Phase 6)**: Depends on Foundational and US1–US3 (extends renderer/controller/lifecycle).
- **Polish (Phase 7)**: Depends on all stories.

### File Conflict Constraints

- `domain/AlbumWidget.kt`: T004 then T005 sequentially.
- `data/repository/AlbumWidgetRepository.kt`: T008 → T019 → T026 (same file, sequential).
- `ui/widget/AlbumWidgetController.kt`: T017 → T021 → T027 → T032.
- `ui/widget/AlbumWidgetProvider.kt`: T018 → T022 → T032.
- `ui/widget/AlbumWidgetRenderer.kt`: T016 → T031 (and T025 touches click extras in T016's file).
- `MainActivity.kt`: T025 → T033; `MainScreen.kt`: T025; `AndroidManifest.xml`: T012 → T025 → T028.
- Test files `AlbumWidgetTest.kt` and `AlbumWidgetRepositoryTest.kt` are extended multiple times; run their tasks sequentially per file.

### Parallel Opportunities

- Setup: T001 and T002 (locale files) in parallel; T003 independent check.
- Foundational: T006 and T007 in parallel; T009 and T010 tests in parallel after T008.
- US1: T011, T012, T013, T016 touch different files and can run in parallel once T010 is done; T014/T015 depend on T013.
- US2: T019 and T020 touch different files and can run in parallel; tests T023/T024 in parallel after implementation.
- US3: tests T029/T030 in parallel after implementation.
- US4: tests T034/T035 in parallel after implementation.

---

## Parallel Example: Foundational

```bash
Task: "Create WidgetPreferences.kt (T006)"
Task: "Update AlbumRepository.kt with albumForWidget (T007)"
Task: "Extend AlbumWidgetTest.kt (T009)"
Task: "Create AlbumWidgetRepositoryTest.kt (T010)"
```

## Parallel Example: User Story 1

```bash
Task: "Create widget metadata and layouts (T011)"
Task: "Declare provider and config activity in AndroidManifest.xml (T012)"
Task: "Create WidgetConfigViewModel (T013)"
Task: "Create AlbumWidgetRenderer (T016)"
```

---

## Implementation Strategy

### MVP First (User Story 1 only)

1. Complete Phase 1 + Phase 2.
2. Complete Phase 3 (US1): place/configure/reconfigure widget and show first image with overlay.
3. **STOP and VALIDATE** quickstart T1–T2.
4. Then implement US2 (rotation/scheduling), US3 (tap/swipe), US4 (placeholders/lifecycle), Polish.

### Incremental Delivery

1. Foundation + US1 → place and configure widget showing an image (MVP).
2. US2 → automatic best-effort 30-second carousel with wrap and single-image behavior.
3. US3 → tap-to-open album and swipe action/receiver for gesture-capable hosts.
4. US4 → placeholders, album changes, resize, multi-widget, cleanup.
5. Polish → localization/security/style audit + CI quality gate.

---

## Notes

- [P] tasks touch different files and have no incomplete dependencies.
- No new Gradle dependencies, no Room migration, no new permissions; exact alarms and foreground
  services are intentionally not used (best-effort 30-second rotation per clarification).
- Standard launchers do not forward horizontal swipes to `RemoteViews`; the swipe contract is a
  broadcast action for hosts that can, with auto-rotation + tap-to-open fallback (FR-008).
- Commit after each task or logical group only with explicit approval (AGENTS.md).

# Phase 1 Data Model: Album Carousel Widget

No Room schema changes. Widget bindings live in Preferences DataStore; albums and cached images are
read from the existing `albums`, `album_entries`, `album_images`, `wallpapers` tables and the
app-private `album_images` cache directory.

## Domain models (`domain/AlbumWidget.kt`)

### Constants

| Name | Value | Notes |
|------|-------|-------|
| `WIDGET_ROTATION_INTERVAL_MS` | `30_000L` | Fixed interval for this release (FR-005/FR-006) |
| `WIDGET_DEFAULT_POSITION` | `0` | First available image on placement |

### `WidgetDirection`

| Value | Meaning |
|-------|---------|
| `NEXT` | Swipe left / forward one image |
| `PREVIOUS` | Swipe right / backward one image |

### `WidgetPlaceholder`

| Value | Meaning |
|-------|---------|
| `NONE` | An image is displayed |
| `ALBUM_MISSING` | Selected album no longer exists |
| `EMPTY_ALBUM` | Album exists but has no images |
| `IMAGES_UNAVAILABLE` | Album has images but none are available locally/decodable |

### `WidgetImage`

| Field | Type | Notes |
|-------|------|-------|
| `wallpaperId` | `String` | Existing wallpaper identifier |
| `localPath` | `String` | Existing cached file path |

### `WidgetAlbum`

| Field | Type | Notes |
|-------|------|-------|
| `id` | `String` | Album identifier |
| `name` | `String` | Display name for overlay/placeholder |
| `images` | `List<WidgetImage>` | Album order, only locally available files |

### `WidgetConfig`

| Field | Type | Persisted | Notes |
|-------|------|-----------|-------|
| `appWidgetId` | `Int` | yes | Key of the binding |
| `albumId` | `String` | yes | Selected album |
| `position` | `Int` | yes | Index in the album order, clamped/wrapped on render |
| `nextAdvanceAtMs` | `Long?` | yes | Elapsed realtime due time; `null` when not rotating |

### `WidgetSnapshot`

| Field | Type | Notes |
|-------|------|-------|
| `config` | `WidgetConfig` | Current binding state |
| `albumName` | `String?` | Album name when known |
| `image` | `WidgetImage?` | Image to render, `null` for placeholders |
| `position` | `Int` | Zero-based index among available images |
| `imageCount` | `Int` | Number of available images (denominator for overlay) |
| `placeholder` | `WidgetPlaceholder` | `NONE` when `image != null` |

## Pure transition rules (`domain/AlbumWidget.kt`)

| Rule | Behavior | Source |
|------|----------|--------|
| Initial snapshot | Album missing → `ALBUM_MISSING`; zero images → `EMPTY_ALBUM`; otherwise position clamped into available range (default 0), show image | Story 1, FR-004, FR-011, FR-012 |
| Overlay | `albumName` and position label `(position + 1)/imageCount`; count reflects available images | FR-021 |
| Next/previous | Wrap modulo `imageCount`; no-op visual for 1 image; next/previous schedule `now + 30s` | FR-005, FR-007, FR-008 |
| Timer advance | When `now >= nextAdvanceAtMs` and `imageCount >= 2`, move to next and set `nextAdvanceAtMs = now + 30s`; otherwise set `nextAdvanceAtMs = null` | FR-005, FR-007 |
| Single image | `nextAdvanceAtMs = null`, no rotation scheduled | FR-007 |
| Placeholder | No timer (`nextAdvanceAtMs = null`); render localized placeholder and album name when known | FR-011, FR-012, FR-013 |
| Next alarm due | Minimum of non-null `nextAdvanceAtMs` across bindings; no alarm when none | Decision 2 in research |
| Missing album config | Keep binding so reconfiguration/recovery is possible; render missing placeholder | FR-012, FR-020 |

## Persistence (`data/prefs/WidgetPreferences.kt`)

DataStore Preferences key `album_widget_configs` holds a JSON-encoded list of `WidgetConfig`.
Defaults: empty list. Unknown fields/corrupt JSON decode to an empty list without crashing.
Atomic operations: `observeConfigs(): Flow<List<WidgetConfig>>`, `configs(): List<WidgetConfig>`,
`bind(appWidgetId, albumId)`, `setPosition(appWidgetId, position, nextAdvanceAtMs)`,
`remove(appWidgetIds)`, `remap(oldIds, newIds)`.

| Operation | Trigger |
|-----------|---------|
| Bind | Configuration confirmation (new or reconfigured widget) |
| Set position/timer | Timer tick, swipe action, render normalization |
| Remove | Widget deleted (`onDeleted`) / provider disabled (`onDisabled`) |
| Remap | System widget restore (`onRestored`) |

## Read model (`data/repository/AlbumWidgetRepository.kt`)

- `suspend fun snapshot(config: WidgetConfig, nowMs: Long): WidgetSnapshot`: reads the album via
  `AlbumRepository`/`AlbumDao`; builds `WidgetAlbum` keeping only `CACHED` items whose `localPath`
  file exists; invokes pure domain logic to resolve placeholder/position/next timer.
- `suspend fun configs(): List<WidgetConfig>` / `observeConfigs()`.
- `suspend fun bind(appWidgetId: Int, albumId: String)`.
- `suspend fun advance(appWidgetId: Int, direction: WidgetDirection, nowMs: Long)`.
- `suspend fun tick(nowMs: Long): List<Int>` advances all due bindings and returns affected widget ids.
- `suspend fun updateTimerForDisplayed(appWidgetId: Int, nowMs: Long)` normalizes timer for the
  current image count.
- `suspend fun albumsForPicker(): List<AlbumSummary>` uses the existing album summaries.

No API/DTO or secrets are involved; no network calls.

## Validation rules

| Rule | Source |
|------|--------|
| Album picker with no albums shows guidance and places no widget | FR-002 / Story 1 scenario 3 |
| Cancelling configuration places/leaves no change | FR-002 |
| Widget binding persists across app restart, reboot and launcher relaunch | FR-003 / SC-003 |
| Position always in `0 until imageCount` for non-empty albums | FR-004 / SC-002 |
| 30-second interval fixed; no user setting | FR-006 |
| Single image never rotates | FR-007 |
| Overlay shows album name and `(pos)/(total)` | FR-021 |
| All user-visible text exists in EN and IT | FR-017 / SC-006 |
| Missing/deleted/empty/offline cases render non-blank placeholders | FR-011–FR-013 / SC-005 |

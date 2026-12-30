# Widget Contracts: Album Carousel Widget

## 1. Widget visual contract

- Root layout is a `RemoteViews`-compatible `FrameLayout`.
- When displaying an image:
  - full-bleed `ImageView` with center-crop scaling of the selected cached album image;
  - subtle overlay with the album name and the current position label `position/total` (for example
    `2/5`), using theme surface/onSurface roles so text stays readable;
  - tapping the widget opens the app on `AlbumDetailRoute(albumId)`.
- When a placeholder is shown (`ALBUM_MISSING`, `EMPTY_ALBUM`, `IMAGES_UNAVAILABLE`):
  - non-blank theme-colored tile with localized placeholder text and the album name when known;
  - `ALBUM_MISSING` offers a localized action that opens the configuration activity for the same
    widget id so the user can choose another album;
  - `EMPTY_ALBUM` and `IMAGES_UNAVAILABLE` show their messages without crashing.
- Resizing: layout remains readable from the declared minimum size up to larger sizes; bitmap is
  regenerated for the current `AppWidgetManager` options on `onAppWidgetOptionsChanged`.
- Colors follow the active app appearance settings (mode + light/dark preset).
- Content descriptions are localized for accessibility.

## 2. Widget metadata contract

`res/xml/album_widget_info.xml`:

- `minWidth`/`minHeight`/`targetCellWidth`/`targetCellHeight` matching a compact image tile,
  `minResizeWidth`/`minResizeHeight`, `resizeMode="horizontal|vertical"`.
- `updatePeriodMillis="0"` (custom alarm chain drives rotation).
- `configure` points to the configuration activity.
- `widgetFeatures="reconfigurable"` (no `configuration_optional`, so album selection is required).
- `widgetCategory="home_screen"`.
- `description` references a localized string.

## 3. Configuration activity contract

- Activity: `AlbumWidgetConfigActivity` (`@AndroidEntryPoint`, `ComponentActivity`), manifest
  action `android.appwidget.action.APPWIDGET_CONFIGURE`, exported for launcher configuration.
- Input: `AppWidgetManager.EXTRA_APPWIDGET_ID` (required; missing id cannot configure).
- UI:
  - title "Choose album" (localized);
  - list of existing albums (name + item count), each selectable;
  - no albums: localized empty guidance and only a cancel/close action;
  - confirm persists `WidgetConfig(appWidgetId, albumId, position = 0, nextAdvanceAtMs = null)`,
    returns `RESULT_OK` with `EXTRA_APPWIDGET_ID`, requests widget update and schedules the alarm;
  - cancel returns `RESULT_CANCELED` and does not create/change a binding.
- Reconfiguration: when launched for an already configured widget id, selecting a new album resets
  position to 0 and updates the existing binding; cancelling keeps the previous binding.

## 4. Timer and scheduling contract

- Interval constant: `30_000 ms`, not user-configurable.
- Best-effort single alarm chain with `AlarmManager.setAndAllowWhileIdle(ELAPSED_REALTIME, dueAt,
  pendingIntent)`; no exact-alarm permission, no foreground service, no persistent notification.
- Alarm broadcast action: `dev.giovannidrago.wallhaven.widget.ACTION_TICK`.
- On tick at `now`:
  - every binding with non-null `nextAdvanceAtMs <= now` advances to next image (if at least two
    available images) and gets `nextAdvanceAtMs = now + 30_000`;
  - non-due bindings are re-rendered only if normalization is needed;
  - reschedule the alarm for the minimum due time across all bindings, or cancel when none.
- When a binding has fewer than two available images or is on a placeholder, its `nextAdvanceAtMs`
  is `null` and it does not schedule an alarm.
- Adding, configuring, resizing, swiping or app-triggered refresh updates positions/timers and
  recomputes the alarm.

## 5. Manual swipe action contract (gesture-capable hosts)

- Broadcast action: `dev.giovannidrago.wallhaven.widget.ACTION_SWIPE`.
- Extras:
  - `EXTRA_APPWIDGET_ID` (`Int`, required);
  - `EXTRA_DIRECTION` (`String`: `NEXT` for swipe left, `PREVIOUS` for swipe right, required).
- Behavior: validates the widget id exists in `WidgetConfig`; unknown ids/directions are ignored;
  next/previous wraps through available images; updates position and restarts the 30-second
  countdown (`nextAdvanceAtMs = now + 30_000`); re-renders and reschedules.
- Standard launchers do not deliver horizontal swipe gestures to `RemoteViews`; on those launchers
  automatic rotation and tap-to-open remain functional (FR-008 fallback). No on-widget navigation
  buttons are added.

## 6. Tap-to-open contract

- Click `PendingIntent` targets `MainActivity` with `EXTRA_OPEN_ALBUM_ID` (album id) and a unique
  request code per widget.
- `MainActivity` is `singleTop`, handles the extra in `onCreate` and `onNewIntent`, clears it after
  consumption, and `MainScreen` navigates to `AlbumDetailRoute(albumId)`.
- If the album no longer exists, navigation still targets the album route and the app's existing
  missing-album behavior applies; the widget itself shows the unavailable placeholder.

## 7. Lifecycle and data-refresh contract

- `onUpdate`: render requested widget ids and reschedule.
- `onDeleted`: remove bindings for deleted ids, cancel/reschedule alarm.
- `onDisabled`: remove all bindings and cancel the alarm.
- `onRestored`: remap old to new widget ids in persisted bindings.
- `onAppWidgetOptionsChanged`: re-render with the new size.
- `MainActivity.onStart` / `onStop`: request a refresh of all widgets so changes to albums/caches
  appear when returning to the home screen, including recovery from placeholders.
- Every render re-reads Room + local files; missing/unreadable files are skipped.

## 8. Localization and privacy contract

- Every new user-visible string (widget label, description, configuration title/labels, placeholders,
  actions, content descriptions) exists in both `values/strings.xml` and
  `values-it/strings.xml`.
- Widget state contains no API key or credentials; no network requests are made while rendering.

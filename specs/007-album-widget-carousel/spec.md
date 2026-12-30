# Feature Specification: Album Carousel Widget

**Feature Branch**: `007-album-widget-carousel`

**Created**: `2026-12-30`

**Status**: Draft

**Input**: User description: "Creazione di un widget che mostri le immagini degli album come un carosello scorrevole che cambia immagine ogni X tempo, per il momento 30 secondi"

## Clarifications

### Session 2026-12-30

- Q: How strictly should the widget change image every 30 seconds, considering that Android limits background updates and exact timing may require a persistent notification and extra battery use? → A: Best-effort 30-second rotation while the device is active, with no persistent notification.
- Q: How should the user manually move to the next or previous image in the widget, given that home screen widgets have limited gesture support across launchers? → A: Swipe left/right where the launcher supports it; tap opens the album.
- Q: How should the user change which album an already placed widget displays after its initial setup? → A: Reopen the album picker from the launcher's widget settings; the unavailable-album placeholder also links to it.
- Q: What information should the widget show on top of the album image while it is rotating? → A: Full-bleed image with a subtle album-name and position overlay (e.g. "2/5").

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Place a widget bound to an album (Priority: P1)

The user adds the app's home screen widget, chooses which album it should display, and places it on
the device home screen. The widget immediately shows the first image of that album.

**Why this priority**: Without a widget that can be placed and bound to an album, the carousel has
nothing to display.

**Independent Test**: Add the widget from the device widget picker, choose an album, confirm the
widget appears on the home screen showing an image from that album, and confirm the chosen album is
remembered across restarts.

**Acceptance Scenarios**:

1. **Given** at least one album with at least one image exists, **When** the user adds the widget
   and selects that album, **Then** the widget appears on the home screen showing an image from the
   selected album.
2. **Given** the album selection step, **When** the user cancels it, **Then** no widget is placed.
3. **Given** no albums exist, **When** the user opens the album selection step, **Then** the user is
   informed that an album is needed and no widget is placed.
4. **Given** the widget has been configured, **When** the device is restarted, **Then** the widget
   still displays the same album.

---

### User Story 2 - Carousel advances every 30 seconds (Priority: P1)

While the widget is on the home screen, it shows one image at a time in album order and switches to
the next image every 30 seconds, wrapping back to the first image after the last one.

**Why this priority**: The timed image carousel is the core behavior requested by the user.

**Independent Test**: Place a widget on an album with multiple images, watch it for several cycles,
and confirm that the displayed image changes in album order every 30 seconds, loops back to the
start, and always shows the album name and current position.

**Acceptance Scenarios**:

1. **Given** a widget bound to an album with three or more images, **When** 30 seconds pass,
   **Then** the widget displays the next image in album order with the updated album-name and
   position overlay.
2. **Given** the widget is displaying the last image of the album, **When** 30 seconds pass,
   **Then** the widget displays the first image of the album.
3. **Given** a widget bound to an album with a single image, **Then** that image stays displayed and
   no rotation occurs.
4. **Given** the widget is displayed on the home screen while the app is not open, **When**
   30 seconds pass, **Then** the image still advances.

---

### User Story 3 - Navigate and open the album from the widget (Priority: P2)

Where the launcher supports it, the user can swipe left or right on the widget to move through the
album's images, and can tap the widget to open the album in the app.

**Why this priority**: Interaction makes the widget useful beyond passive viewing, but automatic
rotation alone already delivers the core value.

**Independent Test**: On a launcher that supports widget gestures, swipe left and right on the widget
and confirm the image changes accordingly; tap the widget and confirm the album opens in the app.
On a launcher without swipe support, confirm rotation and tap-to-open still work.

**Acceptance Scenarios**:

1. **Given** a widget showing an album image on a launcher that supports swipe gestures, **When**
   the user swipes left, **Then** the widget shows the next image and the 30-second timer restarts.
2. **Given** a widget showing an album image on a launcher that supports swipe gestures, **When**
   the user swipes right, **Then** the widget shows the previous image and the 30-second timer
   restarts.
3. **Given** a widget showing an album image, **When** the user taps the widget, **Then** the app
   opens on that album's detail screen.
4. **Given** a launcher that does not support swipe gestures on widgets, **Then** automatic
   rotation continues and tapping still opens the album.

---

### User Story 4 - Graceful behavior for empty, changed or unavailable albums (Priority: P3)

The widget stays understandable when its album is empty, deleted, or its cached images are missing,
and can be reconfigured to point to another album.

**Why this priority**: Edge cases protect the widget from showing blank or broken content over time.

**Independent Test**: Point a widget at an empty album, delete its album, remove cached images, and
reconfigure the widget; confirm each case shows a clear message and recovers when possible.

**Acceptance Scenarios**:

1. **Given** the selected album has no images, **Then** the widget shows an empty-album placeholder
   with the album name.
2. **Given** the selected album is deleted, **Then** the widget shows an unavailable-album placeholder
   instead of crashing or showing a blank tile, and offers to choose another album.
3. **Given** some album images are unavailable locally, **Then** the widget skips them and continues
   rotating through the available images.
4. **Given** the user opens the widget's album picker from the launcher's widget settings,
   **When** a new album is selected, **Then** the widget switches to that album using the same
   30-second rotation behavior.

---

### Edge Cases

- What happens when the last remaining album is deleted while a widget displays it?
- What happens when every image of the selected album is unavailable locally?
- What happens when an image is added to or removed from the album while the widget is running?
- What happens when the widget is resized on the home screen?
- What happens when the device is in battery-saver mode or the home screen is not being viewed?
- What happens when two widgets on the same home screen point to different albums (or the same
  album)?
- What happens when the album has one image only?
- What happens when the user cancels widget configuration from the home screen?
- What happens when the launcher does not support swipe gestures on home screen widgets?
- What happens when the app is force-stopped and the widget is expected to keep rotating?

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The app MUST expose a home screen widget dedicated to album images.
- **FR-002**: When the widget is added, the user MUST be able to choose which existing album it
  displays; cancelling the selection MUST place no widget.
- **FR-003**: Each widget MUST remember its selected album independently, including across app
  restarts, reboots and home screen relaunches.
- **FR-004**: A widget MUST display one image at a time from its selected album, following the
  album's image order.
- **FR-005**: While the device is active, the displayed image MUST advance to the next image every
  30 seconds on a best-effort basis and wrap from the last image back to the first; Android
  background limits may delay an update, and rotation MUST resume when allowed again.
- **FR-006**: The 30-second interval MUST be fixed for this release; it is not user-configurable,
  and no persistent notification is required for rotation.
- **FR-007**: A widget bound to an album with exactly one available image MUST keep that image
  displayed without rotating.
- **FR-008**: On launchers that support widget gestures, users MUST be able to swipe left for the
  next image and right for the previous image; swipe navigation MUST restart the 30-second
  countdown. On launchers without swipe support, automatic rotation and tap-to-open MUST still work.
- **FR-009**: Tapping the widget MUST open the app on the selected album's detail screen.
- **FR-010**: The widget MUST work with the album's locally cached images and MUST NOT require
  network access to display them.
- **FR-011**: An album with no images MUST show an empty-album placeholder with the album name.
- **FR-012**: A deleted or unavailable album MUST show a clear placeholder instead of a blank or
  broken tile, and allow the user to choose another album.
- **FR-013**: If some album images are unavailable locally, the widget MUST skip them and rotate
  through the remaining available images; if none are available it MUST show a placeholder.
- **FR-014**: Changes to album contents (images added, removed or reordered) MUST be reflected the
  next time the widget shows an image, without reconfiguration.
- **FR-015**: Multiple widgets MUST be supported, each with its own album and independent carousel
  position.
- **FR-016**: The widget MUST adapt to the home screen widget size chosen by the user and remain
  readable at the supported sizes.
- **FR-017**: All new user-visible text (widget name, configuration screen, placeholders, actions)
  MUST be provided in both English and Italian.
- **FR-018**: Widget background and text colors MUST follow the app's active appearance settings so
  content stays readable in light and dark mode.
- **FR-019**: The widget MUST NOT expose the API key or any credential, and MUST NOT perform
  authenticated network requests to render album images.
- **FR-020**: An already placed widget MUST be reconfigurable to another album through the
  launcher's widget settings, and the unavailable-album placeholder MUST provide a way to open that
  album picker.
- **FR-021**: While showing an image, the widget MUST display the image full-bleed with a subtle
  overlay of the album name and the current position (for example, "2/5"); the position MUST stay
  consistent with the displayed image and update on every rotation or manual swipe.

### Key Entities *(include if feature involves data)*

- **Widget configuration**: The association between a placed home screen widget and the album it
  displays, plus its current carousel position.
- **Album**: An existing user album with a name and an ordered list of images, each image being
  available locally from the album cache.
- **Carousel state**: The image currently displayed by a widget and the 30-second rotation
  countdown.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: On an active device with the home screen visible, a widget bound to an album with two
  or more available images changes image within 30 seconds (± 2 seconds) of the previous change,
  for at least 90% of transitions over a 5-minute observation.
- **SC-002**: A widget placed on an album with N available images visits every image in album order
  and returns to the first image after N transitions.
- **SC-003**: 100% of widgets keep their selected album after app restart and device reboot.
- **SC-004**: Placing a widget from the picker to a visible configured tile takes under 1 minute for
  a user with an existing album.
- **SC-005**: 100% of empty, deleted and offline-image scenarios show a non-blank, localized
  placeholder instead of a broken widget.
- **SC-006**: 100% of new user-visible strings are available in both English and Italian.
- **SC-007**: With connectivity disabled, a widget bound to a previously populated album still
  displays its cached images and rotates through them.

## Assumptions

- "Widget" means an Android home screen widget placed by the user through the device's widget picker,
  not an in-app component.
- "Album" refers to the existing locally persisted albums feature and its cached full-resolution
  images.
- "Scorrevole" (sliding carousel) means an automatic carousel that advances through the album images
  in order; manual navigation is a left/right swipe where the launcher supports widget gestures,
  with no on-widget navigation buttons required.
- The rotation interval is fixed at 30 seconds for this release, with the 30-second value treated as
  the default "X" that may become configurable in a future feature.
- The widget uses album images already cached locally; downloading missing album images remains the
  existing albums feature's responsibility.
- Android background execution limits (for example Doze, battery saver, or a force-stopped app) may
  delay updates; the 30-second cadence is best-effort while the device is active and the home screen
  is present. Rotation resumes automatically when the system allows it again.
- Widget colors follow the app's persisted appearance settings (mode and light/dark presets).
- Launchers expose the standard widget reconfiguration entry for widgets that support it; on a
  launcher without that entry, changing an available widget's album requires removing and re-adding
  the widget, while the unavailable-album placeholder still offers recovery.
- No new permissions or credentials are required by this feature.

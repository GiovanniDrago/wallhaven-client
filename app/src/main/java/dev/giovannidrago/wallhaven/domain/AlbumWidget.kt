package dev.giovannidrago.wallhaven.domain

/** Fixed carousel rotation interval in milliseconds; not user-configurable. */
const val WIDGET_ROTATION_INTERVAL_MS = 30_000L

/** Default zero-based position selected when a widget is bound to an album. */
const val WIDGET_DEFAULT_POSITION = 0

/** Direction of a manual carousel step. */
enum class WidgetDirection {
	NEXT,
	PREVIOUS
}

/** Reason a widget cannot render an album image instead of showing a photo. */
enum class WidgetPlaceholder {
	NONE,
	ALBUM_MISSING,
	EMPTY_ALBUM,
	IMAGES_UNAVAILABLE
}

/** A locally cached album image ready to be rendered by a widget. */
data class WidgetImage(
	val wallpaperId: String,
	val localPath: String
)

/** Album projection with only its locally available cached images, in album order. */
data class WidgetAlbum(
	val id: String,
	val name: String,
	val images: List<WidgetImage>
)

/**
 * Persistent binding between an app widget and an album.
 *
 * [position] is the zero-based index in album order and is clamped/wrapped on render;
 * [nextAdvanceAtMs] is the elapsed-realtime due time, or `null` when the widget is not rotating.
 */
data class WidgetConfig(
	val appWidgetId: Int,
	val albumId: String,
	val position: Int = WIDGET_DEFAULT_POSITION,
	val nextAdvanceAtMs: Long? = null
)

/**
 * Resolved state rendered by a widget at a given moment.
 *
 * [image] is non-null only when [placeholder] is [WidgetPlaceholder.NONE]; in that case
 * [imageCount] is positive and [position] is within `0 until imageCount`.
 */
data class WidgetSnapshot(
	val config: WidgetConfig,
	val albumName: String?,
	val image: WidgetImage?,
	val position: Int,
	val imageCount: Int,
	val placeholder: WidgetPlaceholder
) {
	/**
	 * Overlay label for the current image, formatted as `(position + 1)/imageCount`.
	 * Requires `imageCount > 0`, which holds whenever an image is displayed.
	 */
	fun positionLabel(): String = "${position + 1}/$imageCount"
}

/**
 * Normalizes [position] into `0 until [imageCount]` by clamping it into range, or `0` when
 * [imageCount] is not positive. Used when a persisted position is out of range, for example after
 * an album shrinks.
 */
fun normalizePosition(position: Int, imageCount: Int): Int {
	if (imageCount <= 0) return 0
	return position.coerceIn(0, imageCount - 1)
}

/**
 * Returns the position after [position], wrapping modulo [imageCount], or `0` when [imageCount] is
 * not positive.
 */
fun nextPosition(position: Int, imageCount: Int): Int {
	if (imageCount <= 0) return 0
	val normalized = normalizePosition(position, imageCount)
	return (normalized + 1) % imageCount
}

/**
 * Returns the position before [position], wrapping modulo [imageCount], or `0` when [imageCount] is
 * not positive.
 */
fun previousPosition(position: Int, imageCount: Int): Int {
	if (imageCount <= 0) return 0
	val normalized = normalizePosition(position, imageCount)
	return if (normalized == 0) imageCount - 1 else normalized - 1
}

/**
 * Returns the due time for the next rotation starting at [nowMs], or `null` when [imageCount] is
 * fewer than two and the widget must not rotate.
 */
fun timerFromNow(nowMs: Long, imageCount: Int): Long? =
	if (imageCount >= 2) nowMs + WIDGET_ROTATION_INTERVAL_MS else null

/**
 * Normalizes [config] for the available [imageCount]: [WidgetConfig.position] is clamped into
 * `0 until imageCount` (or `0` when empty) and [WidgetConfig.nextAdvanceAtMs] becomes `null` when
 * fewer than two images are available, since single-image and placeholder states never rotate.
 */
fun normalizeWidgetConfig(config: WidgetConfig, imageCount: Int): WidgetConfig = config.copy(
	position = normalizePosition(config.position, imageCount),
	nextAdvanceAtMs = if (imageCount >= 2) config.nextAdvanceAtMs else null
)

/**
 * Builds the renderable state for [config] from the resolved [album].
 *
 * A missing album yields [WidgetPlaceholder.ALBUM_MISSING]; an album with no available images
 * yields [WidgetPlaceholder.EMPTY_ALBUM]. Otherwise the position is normalized into
 * `0 until imageCount`, the selected image is returned and [WidgetPlaceholder.NONE] is shown. The
 * returned snapshot carries the normalized config; an existing timer is preserved only when at
 * least two images are available (a bound widget starts with `nextAdvanceAtMs = null` until
 * scheduled).
 */
fun buildWidgetSnapshot(album: WidgetAlbum?, config: WidgetConfig): WidgetSnapshot {
	if (album == null) {
		return WidgetSnapshot(
			config = normalizeWidgetConfig(config, 0),
			albumName = null,
			image = null,
			position = 0,
			imageCount = 0,
			placeholder = WidgetPlaceholder.ALBUM_MISSING
		)
	}
	val imageCount = album.images.size
	val normalizedConfig = normalizeWidgetConfig(config, imageCount)
	if (imageCount == 0) {
		return WidgetSnapshot(
			config = normalizedConfig,
			albumName = album.name,
			image = null,
			position = 0,
			imageCount = 0,
			placeholder = WidgetPlaceholder.EMPTY_ALBUM
		)
	}
	val position = normalizedConfig.position
	return WidgetSnapshot(
		config = normalizedConfig,
		albumName = album.name,
		image = album.images[position],
		position = position,
		imageCount = imageCount,
		placeholder = WidgetPlaceholder.NONE
	)
}

/**
 * Advances [config] when its timer is due at [nowMs] and [imageCount] is at least two.
 *
 * Returns the advanced config with position moved one step forward (wrapping) and
 * `nextAdvanceAtMs = nowMs + WIDGET_ROTATION_INTERVAL_MS`, or `null` when no advance is due.
 * A `null` `nextAdvanceAtMs` means the widget is not rotating and never advances here.
 */
fun advanceConfigAt(config: WidgetConfig, imageCount: Int, nowMs: Long): WidgetConfig? {
	val dueAt = config.nextAdvanceAtMs ?: return null
	if (imageCount < 2 || nowMs < dueAt) return null
	return config.copy(
		position = nextPosition(config.position, imageCount),
		nextAdvanceAtMs = timerFromNow(nowMs, imageCount)
	)
}

/**
 * Applies a manual [direction] step with wrap and restarts the rotation countdown at [nowMs].
 * The resulting timer is `null` when [imageCount] is fewer than two.
 */
fun applySwipe(
	config: WidgetConfig,
	imageCount: Int,
	direction: WidgetDirection,
	nowMs: Long
): WidgetConfig {
	val position = when (direction) {
		WidgetDirection.NEXT -> nextPosition(config.position, imageCount)
		WidgetDirection.PREVIOUS -> previousPosition(config.position, imageCount)
	}
	return config.copy(
		position = position,
		nextAdvanceAtMs = timerFromNow(nowMs, imageCount)
	)
}

/** Returns the earliest non-null `nextAdvanceAtMs` across [configs], or `null` when none exists. */
fun nextAlarmDueAt(configs: List<WidgetConfig>): Long? =
	configs.mapNotNull { it.nextAdvanceAtMs }.minOrNull()

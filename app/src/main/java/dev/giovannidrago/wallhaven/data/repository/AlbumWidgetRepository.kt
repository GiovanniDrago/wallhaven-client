package dev.giovannidrago.wallhaven.data.repository

import dev.giovannidrago.wallhaven.data.db.AlbumDao
import dev.giovannidrago.wallhaven.data.prefs.WidgetPreferences
import dev.giovannidrago.wallhaven.domain.AlbumSummary
import dev.giovannidrago.wallhaven.domain.WidgetConfig
import dev.giovannidrago.wallhaven.domain.WidgetDirection
import dev.giovannidrago.wallhaven.domain.WidgetPlaceholder
import dev.giovannidrago.wallhaven.domain.WidgetSnapshot
import dev.giovannidrago.wallhaven.domain.advanceConfigAt
import dev.giovannidrago.wallhaven.domain.applySwipe
import dev.giovannidrago.wallhaven.domain.buildWidgetSnapshot
import dev.giovannidrago.wallhaven.domain.normalizeWidgetConfig
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Read model for the album carousel widgets.
 *
 * Exposes the persisted widget bindings and resolves the renderable snapshot of a widget from the
 * locally cached album images. No network access or credentials are involved: images come only
 * from the existing album cache and missing files are skipped.
 */
@Singleton
class AlbumWidgetRepository @Inject constructor(
	private val albumRepository: AlbumRepository,
	private val widgetPreferences: WidgetPreferences,
	private val albumDao: AlbumDao
) {
	/** Emits the persisted widget bindings whenever they change. */
	fun observeConfigs(): Flow<List<WidgetConfig>> = widgetPreferences.observeConfigs()

	/** One-shot read of the persisted widget bindings. */
	suspend fun configs(): List<WidgetConfig> = widgetPreferences.configs()

	/** Returns the binding for [appWidgetId], or `null` when the widget has no binding. */
	suspend fun config(appWidgetId: Int): WidgetConfig? = widgetPreferences.config(appWidgetId)

	/** Binds [appWidgetId] to [albumId], resetting position and timer. */
	suspend fun bind(appWidgetId: Int, albumId: String) =
		widgetPreferences.bind(appWidgetId, albumId)

	/** Removes the bindings for [appWidgetIds]; unknown ids are ignored. */
	suspend fun remove(appWidgetIds: Collection<Int>) = widgetPreferences.remove(appWidgetIds)

	/** Renames persisted bindings by pairing [oldIds] and [newIds] by index. */
	suspend fun remap(oldIds: List<Int>, newIds: List<Int>) =
		widgetPreferences.remap(oldIds, newIds)

	/** Returns the existing albums offered by the widget configuration picker. */
	suspend fun albumsForPicker(): List<AlbumSummary> = albumRepository.albums().first()

	/**
	 * Resolves the snapshot to render for [config].
	 *
	 * A missing album yields [WidgetPlaceholder.ALBUM_MISSING]; an existing album with no entries
	 * yields [WidgetPlaceholder.EMPTY_ALBUM]; an existing album with entries but no locally
	 * available cached image yields [WidgetPlaceholder.IMAGES_UNAVAILABLE]. Otherwise the pure
	 * domain rules select the image at the normalized position.
	 *
	 * [nowMs] is part of the read-model signature shared with the rotation callers ([swipe] and
	 * [tick]) but snapshot resolution itself is time-independent, so the parameter is currently
	 * unused.
	 */
	@Suppress("UNUSED_PARAMETER")
	suspend fun snapshot(config: WidgetConfig, nowMs: Long): WidgetSnapshot {
		val album = albumRepository.albumForWidget(config.albumId)
		val snapshot = buildWidgetSnapshot(album, config)
		val hasEntries = album != null && album.images.isEmpty() &&
			albumDao.albumItems(config.albumId).isNotEmpty()
		if (hasEntries) {
			return snapshot.copy(placeholder = WidgetPlaceholder.IMAGES_UNAVAILABLE)
		}
		return snapshot
	}

	/**
	 * Persists the position and timer of [appWidgetId] via [WidgetPreferences.setPosition].
	 * Unknown widget ids are ignored by the preferences layer.
	 */
	suspend fun persistState(appWidgetId: Int, position: Int, nextAdvanceAtMs: Long?) =
		widgetPreferences.setPosition(appWidgetId, position, nextAdvanceAtMs)

	/**
	 * Applies a manual [direction] swipe to [appWidgetId] and restarts the rotation countdown.
	 *
	 * Returns `null` and persists nothing when [appWidgetId] has no binding. The snapshot for the
	 * current album normalizes the config and supplies the available image count; the pure
	 * [applySwipe] rule wraps the position and sets `nextAdvanceAtMs = nowMs + 30_000` when at
	 * least two images are available, or `null` for empty, single-image and placeholder states.
	 * The updated position and timer are persisted via [persistState] and the updated config is
	 * returned.
	 */
	suspend fun swipe(
		appWidgetId: Int,
		direction: WidgetDirection,
		nowMs: Long
	): WidgetConfig? {
		val config = config(appWidgetId) ?: return null
		val snapshot = snapshot(config, nowMs)
		val updated = applySwipe(snapshot.config, snapshot.imageCount, direction, nowMs)
		persistState(updated.appWidgetId, updated.position, updated.nextAdvanceAtMs)
		return updated
	}

	/**
	 * Advances every persisted widget whose rotation timer is due at [nowMs] and that has at
	 * least two available images, normalizing position and timer for single-image and placeholder
	 * widgets.
	 *
	 * Each changed binding is persisted with its new position and timer (advanced bindings get
	 * `nowMs + 30_000`; non-rotating bindings get a `null` timer). Returns the ids of the
	 * bindings whose persisted state changed. Missing, empty or unavailable albums never throw:
	 * their snapshot is a placeholder and their timer is normalized to `null`.
	 */
	suspend fun tick(nowMs: Long): List<Int> {
		val affected = mutableListOf<Int>()
		for (config in configs()) {
			val imageCount = snapshot(config, nowMs).imageCount
			val normalized = normalizeWidgetConfig(config, imageCount)
			val updated = if (imageCount >= 2) {
				advanceConfigAt(normalized, imageCount, nowMs) ?: normalized
			} else {
				normalized
			}
			if (updated != config) {
				persistState(updated.appWidgetId, updated.position, updated.nextAdvanceAtMs)
				affected += updated.appWidgetId
			}
		}
		return affected
	}
}

package dev.giovannidrago.wallhaven.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.giovannidrago.wallhaven.data.repository.AlbumWidgetRepository
import dev.giovannidrago.wallhaven.di.ApplicationScope
import dev.giovannidrago.wallhaven.domain.WIDGET_ROTATION_INTERVAL_MS
import dev.giovannidrago.wallhaven.domain.WidgetConfig
import dev.giovannidrago.wallhaven.domain.WidgetDirection
import dev.giovannidrago.wallhaven.domain.timerFromNow
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Coordinates rendering, timer state and lifecycle updates of the album carousel widgets.
 *
 * Loads the persisted bindings from [AlbumWidgetRepository], resolves each widget snapshot,
 * maintains the per-widget rotation timer, renders it through [AlbumWidgetRenderer] and pushes the
 * resulting views to [AppWidgetManager]. After every state change the best-effort [AlarmManager]
 * chain is resynchronized through [AlbumWidgetScheduler] using elapsed-realtime timestamps.
 *
 * A failure while rendering or updating one widget is isolated so the remaining widgets are still
 * refreshed; cancellation is always propagated.
 */
@Singleton
class AlbumWidgetController @Inject constructor(
	@ApplicationContext private val context: Context,
	private val repository: AlbumWidgetRepository,
	private val renderer: AlbumWidgetRenderer,
	private val scheduler: AlbumWidgetScheduler,
	@ApplicationScope private val scope: CoroutineScope
) {
	/**
	 * Renders and updates the widgets identified by [ids] and reschedules the tick alarm.
	 *
	 * Bindings are loaded once and matched by widget id; ids without a persisted binding are
	 * ignored. Each widget is updated independently so an error on one does not stop the others.
	 */
	suspend fun updateWidgets(ids: Collection<Int>) {
		renderWidgets(ids)
		scheduler.reschedule(repository.configs())
	}

	/**
	 * Advances every due widget for the elapsed-realtime timestamp [nowMs], re-renders the affected
	 * widgets without resetting the timer just stored by the repository, and reschedules the alarm.
	 */
	suspend fun handleTick(nowMs: Long) {
		val affected = repository.tick(nowMs)
		renderWidgets(affected)
		scheduler.reschedule(repository.configs())
	}

	/** Renders the given widgets and persists any normalized position/timer change. */
	private suspend fun renderWidgets(ids: Collection<Int>) {
		if (ids.isEmpty()) return
		val configsById = repository.configs().associateBy { it.appWidgetId }
		val appWidgetManager = AppWidgetManager.getInstance(context)
		for (id in ids) {
			val config = configsById[id] ?: continue
			try {
				val now = SystemClock.elapsedRealtime()
				val snapshot = repository.snapshot(config, now)
				val nextTimer = resolveTimer(config, snapshot.imageCount, now)
				val position = snapshot.position
				if (position != config.position || nextTimer != config.nextAdvanceAtMs) {
					repository.persistState(id, position, nextTimer)
				}
				val options = appWidgetManager.getAppWidgetOptions(id)
				val views = renderer.render(id, snapshot, options)
				appWidgetManager.updateAppWidget(id, views)
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				// Ignore the failure for this widget and continue with the remaining ones.
			}
		}
	}

	/**
	 * Applies a manual swipe [direction] to [appWidgetId], re-renders that widget with its new
	 * position and restarts the rotation countdown, then reschedules the tick alarm.
	 *
	 * Unknown widget ids are ignored without throwing or updating anything.
	 */
	suspend fun handleSwipe(appWidgetId: Int, direction: WidgetDirection) {
		val nowMs = SystemClock.elapsedRealtime()
		repository.swipe(appWidgetId, direction, nowMs) ?: return
		updateWidgets(listOf(appWidgetId))
	}

	/**
	 * Keeps a valid existing timer (between [now] and [now] + the rotation interval, used by
	 * ticks and swipes), otherwise starts a fresh countdown. Single-image and placeholder widgets
	 * never rotate and get a `null` timer.
	 */
	private fun resolveTimer(config: WidgetConfig, imageCount: Int, now: Long): Long? {
		if (imageCount < 2) return null
		val existing = config.nextAdvanceAtMs
		val maxTimer = now + WIDGET_ROTATION_INTERVAL_MS
		if (existing != null && existing in now..maxTimer) return existing
		return timerFromNow(now, imageCount)
	}

	/** Renders and updates every widget with a persisted binding. */
	suspend fun updateAll() {
		updateWidgets(repository.configs().map { it.appWidgetId })
	}

	/**
	 * Re-reads album contents and local files for every bound widget, re-renders them and
	 * reschedules the tick alarm.
	 *
	 * Used by the host activity lifecycle so album edits and cache changes appear as soon as the
	 * user returns to the home screen, including recovery from placeholders.
	 */
	suspend fun refreshAll() {
		updateAll()
	}

	/** Removes the persisted bindings for the deleted widget [ids] and reschedules the alarm. */
	suspend fun onDeleted(ids: List<Int>) {
		repository.remove(ids)
		scheduler.reschedule(repository.configs())
	}

	/** Removes the persisted bindings for all widgets and cancels the tick alarm. */
	suspend fun onDisabled() {
		repository.remove(repository.configs().map { it.appWidgetId })
		scheduler.cancel()
	}

	/** Remaps the bindings from [oldIds] to [newIds], renders them and reschedules the alarm. */
	suspend fun onRestored(oldIds: List<Int>, newIds: List<Int>) {
		repository.remap(oldIds, newIds)
		updateWidgets(newIds)
	}

	/**
	 * Re-renders the widget after its options (for example its size) changed.
	 */
	suspend fun updateOptionsChanged(appWidgetId: Int) {
		updateWidgets(listOf(appWidgetId))
	}

	/** Fire-and-forget wrapper around [updateWidgets] for activities and broadcast receivers. */
	fun requestUpdate(ids: Collection<Int>) {
		val snapshotIds = ids.toList()
		scope.launch { updateWidgets(snapshotIds) }
	}

	/** Fire-and-forget wrapper around [refreshAll] for activities and broadcast receivers. */
	fun requestRefreshAll() {
		scope.launch { refreshAll() }
	}

	/** Fire-and-forget wrapper around [updateAll] for activities and broadcast receivers. */
	fun requestUpdateAll() {
		requestRefreshAll()
	}
}

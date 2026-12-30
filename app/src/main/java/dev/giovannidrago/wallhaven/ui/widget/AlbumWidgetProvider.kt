package dev.giovannidrago.wallhaven.ui.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import dagger.hilt.android.AndroidEntryPoint
import dev.giovannidrago.wallhaven.di.ApplicationScope
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Receives the [AppWidgetProvider] lifecycle callbacks for the album carousel widgets.
 *
 * Every asynchronous callback extends its broadcast lifetime with [goAsync] and hands the work to
 * the injected application scope, so updates keep running while the app is not in the foreground.
 * No UI or Compose dependency is involved.
 */
@AndroidEntryPoint
class AlbumWidgetProvider : AppWidgetProvider() {
	@Inject
	lateinit var controller: AlbumWidgetController

	@Inject
	@field:ApplicationScope
	lateinit var appScope: CoroutineScope

	/**
	 * Lets [AppWidgetProvider] dispatch every broadcast first, so Hilt can inject the provider
	 * fields, then handles the explicit scheduler tick by advancing due widgets.
	 */
	override fun onReceive(context: Context, intent: Intent) {
		super.onReceive(context, intent)
		if (intent.action == AlbumWidgetScheduler.ACTION_TICK) {
			runAsync { controller.handleTick(SystemClock.elapsedRealtime()) }
		}
	}

	/** Renders the requested widget ids. */
	override fun onUpdate(
		context: Context,
		appWidgetManager: AppWidgetManager,
		appWidgetIds: IntArray
	) {
		val ids = appWidgetIds.toList()
		runAsync { controller.updateWidgets(ids) }
	}

	/** Removes the persisted bindings for the deleted widget ids. */
	override fun onDeleted(context: Context, appWidgetIds: IntArray) {
		val ids = appWidgetIds.toList()
		runAsync { controller.onDeleted(ids) }
	}

	/** Removes all persisted bindings when the last widget is removed. */
	override fun onDisabled(context: Context) {
		runAsync { controller.onDisabled() }
	}

	/** Remaps and renders restored widget ids after a backup/restore. */
	override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
		val oldIds = oldWidgetIds.toList()
		val newIds = newWidgetIds.toList()
		runAsync { controller.onRestored(oldIds, newIds) }
	}

	/** Re-renders the widget after its options (for example its size) changed. */
	override fun onAppWidgetOptionsChanged(
		context: Context,
		appWidgetManager: AppWidgetManager,
		appWidgetId: Int,
		newOptions: Bundle
	) {
		runAsync { controller.updateOptionsChanged(appWidgetId) }
	}

	/**
	 * Runs [work] on the application scope while keeping the broadcast alive with [goAsync].
	 *
	 * The pending result is always finished; cancellation is propagated instead of swallowed.
	 */
	private fun runAsync(work: suspend () -> Unit) {
		val pendingResult = goAsync()
		appScope.launch {
			try {
				work()
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				// A failure must not crash the provider; the pending result is still finished.
			} finally {
				pendingResult.finish()
			}
		}
	}
}

package dev.giovannidrago.wallhaven.ui.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import dev.giovannidrago.wallhaven.di.ApplicationScope
import dev.giovannidrago.wallhaven.domain.WidgetDirection
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Handles the manual swipe broadcast action sent by gesture-capable widget hosts.
 *
 * A [ACTION_SWIPE] broadcast carrying a valid widget id and a [EXTRA_DIRECTION] of `NEXT` or
 * `PREVIOUS` is forwarded to [AlbumWidgetController.handleSwipe] on the injected application
 * scope. Unknown actions, widget ids and directions are ignored without throwing.
 */
@AndroidEntryPoint
class AlbumWidgetActionReceiver : BroadcastReceiver() {
	@Inject
	lateinit var controller: AlbumWidgetController

	@Inject
	@field:ApplicationScope
	lateinit var appScope: CoroutineScope

	override fun onReceive(context: Context, intent: Intent) {
		if (intent.action != ACTION_SWIPE) return

		val appWidgetId = intent.getIntExtra(
			AppWidgetManager.EXTRA_APPWIDGET_ID,
			AppWidgetManager.INVALID_APPWIDGET_ID
		)
		if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

		val rawDirection = intent.getStringExtra(EXTRA_DIRECTION)
		val direction = WidgetDirection.entries.firstOrNull { it.name == rawDirection } ?: return

		runAsync { controller.handleSwipe(appWidgetId, direction) }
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
				// A failure must not crash the receiver; the pending result is still finished.
			} finally {
				pendingResult.finish()
			}
		}
	}

	companion object {
		/** Broadcast action carrying a manual carousel swipe. */
		const val ACTION_SWIPE = "dev.giovannidrago.wallhaven.widget.ACTION_SWIPE"

		/** String extra holding the swipe direction (`NEXT` or `PREVIOUS`). */
		const val EXTRA_DIRECTION = "direction"
	}
}

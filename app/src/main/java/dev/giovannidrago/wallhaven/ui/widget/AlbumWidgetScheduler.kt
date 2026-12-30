package dev.giovannidrago.wallhaven.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.giovannidrago.wallhaven.domain.WidgetConfig
import dev.giovannidrago.wallhaven.domain.nextAlarmDueAt
import javax.inject.Inject
import javax.inject.Singleton

private const val ALARM_REQUEST_CODE = 0

/**
 * Schedules the single best-effort alarm chain that advances the album carousel widgets.
 *
 * One inexact [AlarmManager] alarm is kept for the earliest non-null
 * [WidgetConfig.nextAdvanceAtMs] across all bindings, targeting the explicit
 * [AlbumWidgetProvider] tick broadcast. No exact-alarm permission, foreground service or persistent
 * notification is involved; when no binding has a timer the existing alarm is cancelled.
 */
@Singleton
class AlbumWidgetScheduler @Inject constructor(
	@ApplicationContext private val context: Context
) {
	/**
	 * Reschedules the alarm for the earliest timer across [configs], or cancels it when no binding
	 * has a non-null `nextAdvanceAtMs`.
	 *
	 * The due time computed by [nextAlarmDueAt] is an elapsed-realtime timestamp, matching
	 * [AlarmManager.ELAPSED_REALTIME]. Does nothing when [AlarmManager] is unavailable.
	 */
	fun reschedule(configs: List<WidgetConfig>) {
		val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
		val dueAt = nextAlarmDueAt(configs)
		if (dueAt == null) {
			alarmManager.cancel(tickPendingIntent())
			return
		}
		alarmManager.setAndAllowWhileIdle(
			AlarmManager.ELAPSED_REALTIME,
			dueAt,
			tickPendingIntent()
		)
	}

	/** Cancels the pending tick alarm, if any. Does nothing when [AlarmManager] is unavailable. */
	fun cancel() {
		val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
		alarmManager.cancel(tickPendingIntent())
	}

	/** Builds the explicit tick broadcast [PendingIntent] for [AlbumWidgetProvider]. */
	private fun tickPendingIntent(): PendingIntent {
		val intent = Intent(context, AlbumWidgetProvider::class.java).setAction(ACTION_TICK)
		return PendingIntent.getBroadcast(
			context,
			ALARM_REQUEST_CODE,
			intent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
	}

	companion object {
		/** Broadcast action delivered to [AlbumWidgetProvider] when the rotation timer fires. */
		const val ACTION_TICK = "dev.giovannidrago.wallhaven.widget.ACTION_TICK"
	}
}

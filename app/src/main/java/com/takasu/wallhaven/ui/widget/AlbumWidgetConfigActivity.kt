package com.takasu.wallhaven.ui.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import com.takasu.wallhaven.ui.theme.WallhavenTheme
import javax.inject.Inject

/**
 * Hosts [WidgetConfigScreen] when an album carousel widget is added or reconfigured.
 *
 * The result defaults to [RESULT_CANCELED] so leaving the screen without confirming (cancel
 * button or back press) neither creates nor changes a persisted binding. On confirmation the
 * binding chosen by the view model is already persisted; this activity reports [RESULT_OK] with
 * the widget id and requests a widget refresh. When reconfigured, cancelling keeps the existing
 * binding untouched.
 */
@AndroidEntryPoint
class AlbumWidgetConfigActivity : ComponentActivity() {

	@Inject
	lateinit var controller: AlbumWidgetController

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()

		val appWidgetId = intent?.getIntExtra(
			AppWidgetManager.EXTRA_APPWIDGET_ID,
			AppWidgetManager.INVALID_APPWIDGET_ID
		) ?: AppWidgetManager.INVALID_APPWIDGET_ID

		// Cancel is the default result for any path that does not explicitly confirm.
		setResult(RESULT_CANCELED, resultIntent(appWidgetId))
		if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
			finish()
			return
		}

		setContent {
			WallhavenTheme {
				WidgetConfigScreen(
					appWidgetId = appWidgetId,
					onConfirmed = {
						setResult(RESULT_OK, resultIntent(appWidgetId))
						controller.requestUpdate(listOf(appWidgetId))
						finish()
					},
					onCancel = {
						setResult(RESULT_CANCELED, resultIntent(appWidgetId))
						finish()
					}
				)
			}
		}
	}

	private fun resultIntent(appWidgetId: Int): Intent =
		Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
}

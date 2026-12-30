package dev.giovannidrago.wallhaven

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.giovannidrago.wallhaven.ui.MainScreen
import dev.giovannidrago.wallhaven.ui.theme.ThemeViewModel
import dev.giovannidrago.wallhaven.ui.theme.WallhavenTheme
import dev.giovannidrago.wallhaven.ui.theme.darkPreset
import dev.giovannidrago.wallhaven.ui.theme.lightPreset
import dev.giovannidrago.wallhaven.ui.widget.AlbumWidgetController
import dev.giovannidrago.wallhaven.ui.widget.EXTRA_OPEN_ALBUM_ID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
	@Inject
	lateinit var widgetController: AlbumWidgetController

	private val themeViewModel: ThemeViewModel by viewModels()
	private val openAlbumId = MutableStateFlow<String?>(null)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		readOpenAlbumIntent(intent)
		enableEdgeToEdge()
		setContent {
			val settings by themeViewModel.settings.collectAsStateWithLifecycle()
			val pendingAlbumId by openAlbumId.collectAsStateWithLifecycle()
			val systemDark = isSystemInDarkTheme()
			val darkTheme = settings.isDark(systemDark)
			val preset = if (darkTheme) {
				darkPreset(settings.darkPresetId)
			} else {
				lightPreset(settings.lightPresetId)
			}
			WallhavenTheme(colorScheme = preset.colorScheme, darkTheme = darkTheme) {
				MainScreen(
					openAlbumId = pendingAlbumId,
					onOpenAlbumHandled = {
						openAlbumId.value = null
						intent?.removeExtra(EXTRA_OPEN_ALBUM_ID)
					}
				)
			}
		}
	}

	/** Requests a fire-and-forget refresh of all album widgets when the app becomes visible. */
	override fun onStart() {
		super.onStart()
		widgetController.requestRefreshAll()
	}

	/** Requests a fire-and-forget refresh of all album widgets before the app goes to background. */
	override fun onStop() {
		widgetController.requestRefreshAll()
		super.onStop()
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		readOpenAlbumIntent(intent)
	}

	private fun readOpenAlbumIntent(intent: Intent?) {
		val albumId = intent
			?.getStringExtra(EXTRA_OPEN_ALBUM_ID)
			?.takeIf { it.isNotBlank() }
			?: return
		openAlbumId.value = albumId
	}
}

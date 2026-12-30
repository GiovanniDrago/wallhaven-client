package dev.giovannidrago.wallhaven.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.giovannidrago.wallhaven.MainActivity
import dev.giovannidrago.wallhaven.R
import dev.giovannidrago.wallhaven.data.prefs.ThemePreferences
import dev.giovannidrago.wallhaven.domain.ThemeSettings
import dev.giovannidrago.wallhaven.domain.WidgetPlaceholder
import dev.giovannidrago.wallhaven.domain.WidgetSnapshot
import dev.giovannidrago.wallhaven.ui.theme.darkPreset
import dev.giovannidrago.wallhaven.ui.theme.lightPreset
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Intent extra carrying the album id when a widget tap opens [MainActivity]. */
const val EXTRA_OPEN_ALBUM_ID = "dev.giovannidrago.wallhaven.extra.OPEN_ALBUM_ID"

private const val MAX_BITMAP_SIDE_PX = 512
private const val FALLBACK_WIDTH_DP = 320
private const val FALLBACK_HEIGHT_DP = 160
private const val OVERLAY_ALPHA = 0.75f
private const val ACTION_ALPHA = 0.9f
private const val CONFIG_REQUEST_CODE_MASK = 0x10000

/**
 * Builds the [RemoteViews] for an album carousel widget from a [WidgetSnapshot].
 *
 * Colors follow the active app theme (persisted preferences, plus system night mode when the
 * appearance mode is system) using Material 3 roles. Local album images are decoded off the main
 * dispatcher, downsampled for the widget size and capped at [MAX_BITMAP_SIDE_PX] on the longest
 * side in [Bitmap.Config.RGB_565], so the parcelled views stay well below the binder transaction
 * limit. Rendering never accesses the network or an API key.
 */
@Singleton
class AlbumWidgetRenderer @Inject constructor(
	@ApplicationContext private val context: Context,
	private val themePreferences: ThemePreferences
) {
	/**
	 * Renders [snapshot] for [appWidgetId].
	 *
	 * [options] is read as `OPTION_APPWIDGET_MIN_WIDTH`/`OPTION_APPWIDGET_MIN_HEIGHT` in dp to size
	 * the decoded bitmap, falling back to 320x160 dp when missing or non-positive. A missing or
	 * undecodable image renders the [WidgetPlaceholder.IMAGES_UNAVAILABLE] tile instead of crashing.
	 * The root view opens [MainActivity] with [EXTRA_OPEN_ALBUM_ID] set to the bound album id and a
	 * request code unique per widget id. Placeholders hide image, overlay and action except for
	 * [WidgetPlaceholder.ALBUM_MISSING], whose action opens [AlbumWidgetConfigActivity] for
	 * [appWidgetId] so the user can choose another album.
	 */
	suspend fun render(
		appWidgetId: Int,
		snapshot: WidgetSnapshot,
		options: Bundle? = null
	): RemoteViews {
		val colorScheme = resolveColorScheme()
		val views = RemoteViews(context.packageName, R.layout.album_widget)
		applyTheme(views, colorScheme)
		applyContentDescriptions(views)
		applyClickIntent(views, appWidgetId, snapshot.config.albumId)

		val image = snapshot.image
		if (snapshot.placeholder == WidgetPlaceholder.NONE && image != null) {
			val (targetWidthPx, targetHeightPx) = targetSizePx(options)
			val bitmap = withContext(Dispatchers.IO) {
				decodeWidgetBitmap(image.localPath, targetWidthPx, targetHeightPx)
			}
			if (bitmap != null) {
				renderImage(views, snapshot, bitmap)
				return views
			}
			renderPlaceholder(
				views,
				WidgetPlaceholder.IMAGES_UNAVAILABLE,
				snapshot.albumName,
				appWidgetId
			)
			return views
		}

		val placeholder = when (snapshot.placeholder) {
			WidgetPlaceholder.NONE -> WidgetPlaceholder.IMAGES_UNAVAILABLE
			else -> snapshot.placeholder
		}
		renderPlaceholder(views, placeholder, snapshot.albumName, appWidgetId)
		return views
	}

	private suspend fun resolveColorScheme(): ColorScheme {
		val settings = try {
			themePreferences.settings.first()
		} catch (e: CancellationException) {
			throw e
		} catch (_: Exception) {
			ThemeSettings()
		}
		val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
		val preset = if (settings.isDark(uiMode == Configuration.UI_MODE_NIGHT_YES)) {
			darkPreset(settings.darkPresetId)
		} else {
			lightPreset(settings.lightPresetId)
		}
		return preset.colorScheme
	}

	private fun applyTheme(views: RemoteViews, colors: ColorScheme) {
		views.setInt(R.id.widget_root, "setBackgroundColor", colors.surface.toArgb())
		views.setInt(
			R.id.widget_overlay,
			"setBackgroundColor",
			colors.surface.copy(alpha = OVERLAY_ALPHA).toArgb()
		)
		views.setTextColor(R.id.widget_album_name, colors.onSurface.toArgb())
		views.setTextColor(R.id.widget_position, colors.onSurfaceVariant.toArgb())
		views.setInt(R.id.widget_placeholder, "setBackgroundColor", colors.surface.toArgb())
		views.setTextColor(R.id.widget_placeholder, colors.onSurface.toArgb())
		views.setInt(
			R.id.widget_placeholder_action,
			"setBackgroundColor",
			colors.primary.copy(alpha = ACTION_ALPHA).toArgb()
		)
		views.setTextColor(R.id.widget_placeholder_action, colors.onPrimary.toArgb())
	}

	private fun applyContentDescriptions(views: RemoteViews) {
		views.setContentDescription(
			R.id.widget_image,
			context.getString(R.string.cd_album_widget_image)
		)
		views.setContentDescription(
			R.id.widget_overlay,
			context.getString(R.string.cd_album_widget_overlay)
		)
		views.setContentDescription(
			R.id.widget_placeholder_action,
			context.getString(R.string.cd_album_widget_placeholder_action)
		)
	}

	private fun applyClickIntent(views: RemoteViews, appWidgetId: Int, albumId: String) {
		val intent = Intent(context, MainActivity::class.java)
			.putExtra(EXTRA_OPEN_ALBUM_ID, albumId)
			.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		val pendingIntent = PendingIntent.getActivity(
			context,
			appWidgetId,
			intent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
		views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
	}

	private fun renderImage(views: RemoteViews, snapshot: WidgetSnapshot, bitmap: Bitmap) {
		views.setViewVisibility(R.id.widget_image, View.VISIBLE)
		views.setImageViewBitmap(R.id.widget_image, bitmap)
		views.setViewVisibility(R.id.widget_overlay, View.VISIBLE)
		views.setViewVisibility(R.id.widget_placeholder, View.GONE)
		views.setViewVisibility(R.id.widget_placeholder_action, View.GONE)
		views.setTextViewText(R.id.widget_album_name, albumLabel(snapshot.albumName))
		views.setTextViewText(
			R.id.widget_position,
			context.getString(
				R.string.album_widget_position_format,
				snapshot.position + 1,
				snapshot.imageCount
			)
		)
	}

	private fun renderPlaceholder(
		views: RemoteViews,
		placeholder: WidgetPlaceholder,
		albumName: String?,
		appWidgetId: Int
	) {
		views.setViewVisibility(R.id.widget_image, View.GONE)
		views.setViewVisibility(R.id.widget_overlay, View.GONE)
		views.setViewVisibility(R.id.widget_placeholder, View.VISIBLE)
		views.setTextViewText(R.id.widget_placeholder, placeholderText(placeholder, albumName))
		if (placeholder == WidgetPlaceholder.ALBUM_MISSING) {
			views.setViewVisibility(R.id.widget_placeholder_action, View.VISIBLE)
			views.setTextViewText(
				R.id.widget_placeholder_action,
				context.getString(R.string.album_widget_action_choose_album)
			)
			applyConfigActionIntent(views, appWidgetId)
		} else {
			views.setViewVisibility(R.id.widget_placeholder_action, View.GONE)
		}
	}

	private fun applyConfigActionIntent(views: RemoteViews, appWidgetId: Int) {
		val intent = Intent(context, AlbumWidgetConfigActivity::class.java)
			.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
			.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
		val pendingIntent = PendingIntent.getActivity(
			context,
			appWidgetId xor CONFIG_REQUEST_CODE_MASK,
			intent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)
		views.setOnClickPendingIntent(R.id.widget_placeholder_action, pendingIntent)
	}

	private fun placeholderText(placeholder: WidgetPlaceholder, albumName: String?): String =
		when (placeholder) {
			WidgetPlaceholder.ALBUM_MISSING ->
				context.getString(R.string.album_widget_placeholder_album_missing)
			WidgetPlaceholder.EMPTY_ALBUM ->
				context.getString(
					R.string.album_widget_placeholder_empty_album,
					albumLabel(albumName)
				)
			WidgetPlaceholder.IMAGES_UNAVAILABLE, WidgetPlaceholder.NONE ->
				context.getString(
					R.string.album_widget_placeholder_images_unavailable,
					albumLabel(albumName)
				)
		}

	private fun albumLabel(albumName: String?): String =
		albumName?.takeIf { it.isNotBlank() } ?: context.getString(R.string.album_default_name)

	private fun targetSizePx(options: Bundle?): Pair<Int, Int> {
		val density = context.resources.displayMetrics.density
		val minWidthDp = options
			?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
			?.takeIf { it > 0 } ?: FALLBACK_WIDTH_DP
		val minHeightDp = options
			?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
			?.takeIf { it > 0 } ?: FALLBACK_HEIGHT_DP
		val widthPx = (minWidthDp * density).roundToInt().coerceAtLeast(1)
		val heightPx = (minHeightDp * density).roundToInt().coerceAtLeast(1)
		return widthPx to heightPx
	}

	private fun decodeWidgetBitmap(
		localPath: String,
		targetWidthPx: Int,
		targetHeightPx: Int
	): Bitmap? {
		if (localPath.isBlank()) return null
		if (!File(localPath).isFile) return null
		return try {
			val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
			BitmapFactory.decodeFile(localPath, bounds)
			if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

			val sampleWidth = targetWidthPx.coerceAtMost(MAX_BITMAP_SIDE_PX)
			val sampleHeight = targetHeightPx.coerceAtMost(MAX_BITMAP_SIDE_PX)
			val decodeOptions = BitmapFactory.Options().apply {
				inSampleSize = calculateInSampleSize(
					bounds.outWidth,
					bounds.outHeight,
					sampleWidth,
					sampleHeight
				)
				inPreferredConfig = Bitmap.Config.RGB_565
			}
			val decoded = BitmapFactory.decodeFile(localPath, decodeOptions) ?: return null
			val scaled = scaleToMaxSide(decoded, MAX_BITMAP_SIDE_PX)
			if (scaled !== decoded) {
				decoded.recycle()
			}
			ensureRgb565(scaled)
		} catch (_: Exception) {
			null
		} catch (_: OutOfMemoryError) {
			null
		}
	}

	private fun calculateInSampleSize(
		width: Int,
		height: Int,
		targetWidth: Int,
		targetHeight: Int
	): Int {
		var sampleSize = 1
		while (width / (sampleSize * 2) >= targetWidth && height / (sampleSize * 2) >= targetHeight) {
			sampleSize *= 2
		}
		return sampleSize
	}

	private fun scaleToMaxSide(source: Bitmap, maxSide: Int): Bitmap {
		val longestSide = maxOf(source.width, source.height)
		if (longestSide <= maxSide) return source
		val scale = maxSide.toFloat() / longestSide.toFloat()
		val width = (source.width * scale).roundToInt().coerceAtLeast(1)
		val height = (source.height * scale).roundToInt().coerceAtLeast(1)
		return Bitmap.createScaledBitmap(source, width, height, true)
	}

	private fun ensureRgb565(bitmap: Bitmap): Bitmap? {
		if (bitmap.config == Bitmap.Config.RGB_565) return bitmap
		val converted = bitmap.copy(Bitmap.Config.RGB_565, false)
		bitmap.recycle()
		return converted
	}
}

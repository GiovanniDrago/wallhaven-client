package dev.giovannidrago.wallhaven.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.giovannidrago.wallhaven.domain.WidgetConfig
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persists the album bindings of the home screen widgets as a JSON list in the existing
 * Preferences DataStore.
 *
 * Every mutation runs inside a single DataStore edit that decodes the latest stored value,
 * transforms it and writes it back, so concurrent operations are atomic. Missing, corrupt or
 * incompatible stored JSON decodes to an empty list instead of crashing.
 */
@Singleton
class WidgetPreferences @Inject constructor(
	private val dataStore: DataStore<Preferences>
) {
	/** Emits the persisted bindings whenever they change; missing or corrupt data yields `[]`. */
	fun observeConfigs(): Flow<List<WidgetConfig>> = dataStore.data.map { preferences ->
		preferences.decodeConfigs()
	}

	/** One-shot read of the persisted bindings in storage order. */
	suspend fun configs(): List<WidgetConfig> = dataStore.data.first().decodeConfigs()

	/** Returns the binding for [appWidgetId], or `null` when the widget has no binding. */
	suspend fun config(appWidgetId: Int): WidgetConfig? =
		configs().firstOrNull { it.appWidgetId == appWidgetId }

	/**
	 * Adds a binding for [appWidgetId] or replaces the existing one, resetting the carousel to
	 * position 0 with no pending timer. Other bindings keep their current order and state.
	 */
	suspend fun bind(appWidgetId: Int, albumId: String) {
		val replacement = WidgetConfig(
			appWidgetId = appWidgetId,
			albumId = albumId,
			position = 0,
			nextAdvanceAtMs = null
		)
		update { current ->
			if (current.any { it.appWidgetId == appWidgetId }) {
				current.map { config -> if (config.appWidgetId == appWidgetId) replacement else config }
			} else {
				current + replacement
			}
		}
	}

	/**
	 * Updates the carousel position and timer of an existing binding. Unknown widget ids are
	 * ignored without modifying storage.
	 */
	suspend fun setPosition(appWidgetId: Int, position: Int, nextAdvanceAtMs: Long?) {
		update { current ->
			current.map { config ->
				if (config.appWidgetId == appWidgetId) {
					config.copy(position = position, nextAdvanceAtMs = nextAdvanceAtMs)
				} else {
					config
				}
			}
		}
	}

	/** Removes the bindings associated with [appWidgetIds]; unknown ids are ignored. */
	suspend fun remove(appWidgetIds: Collection<Int>) {
		if (appWidgetIds.isEmpty()) return
		val ids = appWidgetIds.toSet()
		update { current -> current.filterNot { it.appWidgetId in ids } }
	}

	/**
	 * Renames the persisted bindings by pairing [oldIds] and [newIds] by index, preserving album,
	 * position and timer. When the lists have different sizes only the first
	 * `minOf(oldIds.size, newIds.size)` pairs are applied and unmatched ids stay unchanged.
	 * Remapping uses the original ids for every entry, so overlapping pairs such as `1 -> 2` and
	 * `2 -> 3` do not chain.
	 */
	suspend fun remap(oldIds: List<Int>, newIds: List<Int>) {
		val mapping = oldIds.zip(newIds).toMap()
		if (mapping.isEmpty()) return
		update { current ->
			current.map { config ->
				val newId = mapping[config.appWidgetId]
				if (newId == null || newId == config.appWidgetId) {
					config
				} else {
					config.copy(appWidgetId = newId)
				}
			}
		}
	}

	private suspend fun update(transform: (List<WidgetConfig>) -> List<WidgetConfig>) {
		dataStore.edit { preferences ->
			val current = preferences.decodeConfigs()
			val updated = transform(current)
			if (updated != current) {
				preferences[KEY_ALBUM_WIDGET_CONFIGS] = encodeConfigs(updated)
			}
		}
	}
}

private fun Preferences.decodeConfigs(): List<WidgetConfig> {
	val stored = this[KEY_ALBUM_WIDGET_CONFIGS] ?: return emptyList()
	return runCatching {
		JSON.decodeFromString<List<StoredWidgetConfig>>(stored).map { it.toDomain() }
	}.getOrDefault(emptyList())
}

private fun encodeConfigs(configs: List<WidgetConfig>): String =
	JSON.encodeToString(configs.map { StoredWidgetConfig.from(it) })

@Serializable
private data class StoredWidgetConfig(
	val appWidgetId: Int,
	val albumId: String,
	val position: Int = 0,
	val nextAdvanceAtMs: Long? = null
) {
	fun toDomain(): WidgetConfig = WidgetConfig(
		appWidgetId = appWidgetId,
		albumId = albumId,
		position = position,
		nextAdvanceAtMs = nextAdvanceAtMs
	)

	companion object {
		fun from(config: WidgetConfig): StoredWidgetConfig = StoredWidgetConfig(
			appWidgetId = config.appWidgetId,
			albumId = config.albumId,
			position = config.position,
			nextAdvanceAtMs = config.nextAdvanceAtMs
		)
	}
}

private val JSON = Json {
	ignoreUnknownKeys = true
	encodeDefaults = true
}

private val KEY_ALBUM_WIDGET_CONFIGS = stringPreferencesKey("album_widget_configs")

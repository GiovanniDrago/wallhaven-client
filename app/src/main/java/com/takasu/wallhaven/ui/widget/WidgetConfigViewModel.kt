package com.takasu.wallhaven.ui.widget

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import com.takasu.wallhaven.data.repository.AlbumWidgetRepository
import com.takasu.wallhaven.domain.AlbumSummary
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the album picker shown while configuring an album carousel widget.
 *
 * [albums] is the list offered to the user; an empty list after loading means there is nothing to
 * bind and the screen shows its empty guidance. [selectedAlbumId] is the currently selected album
 * or `null` when nothing is selected yet. [loading] is `true` until [WidgetConfigViewModel.loadAlbums]
 * completes.
 */
data class WidgetConfigUiState(
	val albums: List<AlbumSummary> = emptyList(),
	val selectedAlbumId: String? = null,
	val loading: Boolean = true,
	val binding: Boolean = false,
	val bindError: Boolean = false
)

/**
 * View model backing the widget configuration screen.
 *
 * Reads the available albums and persists the widget binding only through
 * [AlbumWidgetRepository]; it has no direct access to DAO, network or preference storage.
 */
@HiltViewModel
class WidgetConfigViewModel @Inject constructor(
	private val repository: AlbumWidgetRepository
) : ViewModel() {
	private val _uiState = MutableStateFlow(WidgetConfigUiState())

	/** Observable state of the album picker. */
	val uiState: StateFlow<WidgetConfigUiState> = _uiState.asStateFlow()

	/**
	 * Loads the existing albums from [AlbumWidgetRepository.albumsForPicker].
	 *
	 * A failure yields an empty album list instead of crashing; either way [loading] becomes
	 * `false` when the load finishes. A previously selected album is kept only if it is still in
	 * the loaded list.
	 */
	fun loadAlbums() {
		_uiState.update { it.copy(loading = true) }
		viewModelScope.launch {
			val albums = try {
				repository.albumsForPicker()
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				emptyList()
			}
			_uiState.update { current ->
				val selected = current.selectedAlbumId?.takeIf { id -> albums.any { it.id == id } }
				current.copy(albums = albums, selectedAlbumId = selected, loading = false)
			}
		}
	}

	/** Marks [albumId] as the selected album in [uiState]. */
	fun selectAlbum(albumId: String) {
		_uiState.update { it.copy(selectedAlbumId = albumId, bindError = false) }
	}

	/**
	 * Persists the binding of [appWidgetId] to [albumId] through [AlbumWidgetRepository.bind] and
	 * reports success in [onResult] on the main dispatcher. A persistence failure is reported as
	 * `false` rather than propagated as a crash. Cancelling the view model skips the callback.
	 */
	fun bindAlbum(appWidgetId: Int, albumId: String, onResult: (Boolean) -> Unit) {
		if (_uiState.value.binding) return
		_uiState.update { it.copy(binding = true, bindError = false) }
		viewModelScope.launch {
			val bound = try {
				repository.bind(appWidgetId, albumId)
				true
			} catch (e: CancellationException) {
				throw e
			} catch (_: Exception) {
				false
			}
			_uiState.update { it.copy(binding = false, bindError = !bound) }
			onResult(bound)
		}
	}

	/** Alias of [bindAlbum] for confirm actions in the configuration screen. */
	fun confirm(appWidgetId: Int, albumId: String, onResult: (Boolean) -> Unit) =
		bindAlbum(appWidgetId, albumId, onResult)
}

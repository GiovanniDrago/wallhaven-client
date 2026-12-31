package com.takasu.wallhaven.ui.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.takasu.wallhaven.R
import com.takasu.wallhaven.domain.AlbumSummary
import com.takasu.wallhaven.ui.components.EmptyState

/**
 * Album picker shown when an album carousel widget is added or reconfigured.
 *
 * Loads the existing albums through [WidgetConfigViewModel] and reports the chosen binding via
 * [onConfirmed]. Cancelling only invokes [onCancel], leaving any existing widget binding untouched.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetConfigScreen(
	appWidgetId: Int,
	onConfirmed: () -> Unit,
	onCancel: () -> Unit,
	viewModel: WidgetConfigViewModel = hiltViewModel()
) {
	val uiState by viewModel.uiState.collectAsStateWithLifecycle()

	LaunchedEffect(Unit) {
		viewModel.loadAlbums()
	}

	fun confirmSelection(albumId: String) {
		viewModel.confirm(appWidgetId, albumId) { ok ->
			if (ok) onConfirmed()
		}
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text(stringResource(R.string.album_widget_config_title)) }
			)
		},
		bottomBar = {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.background(MaterialTheme.colorScheme.surface)
					.navigationBarsPadding()
					.padding(16.dp),
				horizontalAlignment = Alignment.End
			) {
				if (uiState.bindError) {
					Text(
						text = stringResource(R.string.album_widget_config_error),
						color = MaterialTheme.colorScheme.error,
						style = MaterialTheme.typography.bodySmall,
						modifier = Modifier
							.fillMaxWidth()
							.padding(bottom = 8.dp)
					)
				}
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
					verticalAlignment = Alignment.CenterVertically
				) {
					TextButton(onClick = onCancel, enabled = !uiState.binding) {
						Text(stringResource(R.string.album_widget_config_cancel))
					}
					if (!uiState.loading && uiState.albums.isNotEmpty()) {
						Button(
							onClick = {
								val selectedId = uiState.selectedAlbumId
								if (selectedId != null) {
									confirmSelection(selectedId)
								}
							},
							enabled = uiState.selectedAlbumId != null && !uiState.binding
						) {
							Text(stringResource(R.string.album_widget_config_confirm))
						}
					}
				}
			}
		}
	) { padding ->
		when {
			uiState.loading -> Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
				contentAlignment = Alignment.Center
			) {
				CircularProgressIndicator()
			}
			uiState.albums.isEmpty() -> EmptyState(
				text = stringResource(R.string.album_widget_config_no_albums),
				modifier = Modifier.padding(padding)
			)
			else -> LazyColumn(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
				contentPadding = PaddingValues(12.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp)
			) {
				items(uiState.albums, key = { it.id }) { album ->
					AlbumOptionRow(
						album = album,
						selected = album.id == uiState.selectedAlbumId,
						onClick = {
							if (!uiState.binding) {
								viewModel.selectAlbum(album.id)
								confirmSelection(album.id)
							}
						}
					)
				}
			}
		}
	}
}

@Composable
private fun AlbumOptionRow(
	album: AlbumSummary,
	selected: Boolean,
	onClick: () -> Unit
) {
	Card(
		onClick = onClick,
		shape = RoundedCornerShape(14.dp),
		colors = CardDefaults.cardColors(
			containerColor = if (selected) {
				MaterialTheme.colorScheme.secondaryContainer
			} else {
				MaterialTheme.colorScheme.surfaceVariant
			}
		),
		modifier = Modifier.fillMaxWidth()
	) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(12.dp),
			verticalAlignment = Alignment.CenterVertically
		) {
			RadioButton(selected = selected, onClick = null)
			Column(
				modifier = Modifier
					.weight(1f)
					.padding(start = 12.dp)
			) {
				Text(
					text = album.name,
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					text = stringResource(R.string.album_item_count, album.itemCount),
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}
	}
}

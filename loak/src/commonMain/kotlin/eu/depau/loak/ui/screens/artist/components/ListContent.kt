package eu.depau.loak.ui.screens.artist.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.count_artists
import eu.depau.loak.generated.resources.info_no_artists
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import eu.depau.loak.domain.models.DomainAlbum
import eu.depau.loak.domain.models.DomainArtist
import eu.depau.loak.domain.models.DomainArtistListType
import eu.depau.loak.domain.models.settings.ListViewMode
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Artist
import eu.depau.loak.ui.components.common.AlphabeticalScroller
import eu.depau.loak.ui.components.common.AlphabeticalScrollerWidth
import eu.depau.loak.ui.components.common.ContentUnavailable
import eu.depau.loak.ui.components.common.libraryEmptyLabel
import eu.depau.loak.ui.components.layouts.ArtGrid
import eu.depau.loak.ui.core.UiState
import eu.depau.loak.ui.screens.artist.ArtistListScreenGridItem
import eu.depau.loak.ui.util.withoutTop
import eu.depau.loak.ui.util.loakAnimateItem

@Composable
fun ArtistListScreenContent(
	state: UiState<ImmutableList<DomainArtist>>,
	starred: Boolean,
	selectedSorting: DomainArtistListType,
	gridState: LazyGridState,
	scrollBehavior: TopAppBarScrollBehavior,
	innerPadding: PaddingValues,
	nested: Boolean,
	selectedArtist: DomainArtist?,
	selectedArtistAlbums: ImmutableList<DomainAlbum>?,
	selectedViewMode: ListViewMode,
	onUpdateSelection: (DomainArtist) -> Unit,
	onClearSelection: () -> Unit,
	onSetStarred: (Boolean) -> Unit,
	onPlayNext: () -> Unit,
	onAddToQueue: () -> Unit,
) {

	val data = state.data.orEmpty()

	val totalArtistCount = data.size

	val grouped = data.groupBy { it.name.firstOrNull()?.uppercaseChar() ?: '#' }
		.toList()
		.sortedBy { it.first }

	val headerIndices = remember(grouped) {
		var currentIndex = 1
		grouped.map { (letter, artists) ->
			val pos = currentIndex
			currentIndex += artists.size + 1
			letter.toString() to pos
		}.toImmutableList()
	}

	val textPadding = PaddingValues(
		horizontal = if (selectedViewMode == ListViewMode.List) 16.dp else 0.dp,
		vertical = 8.dp
	)

	Box {
		ArtGrid(
			modifier = if (!nested)
				Modifier.fillMaxSize()
					.nestedScroll(scrollBehavior.nestedScrollConnection)
			else Modifier.fillMaxSize(),
			state = gridState,
			// the letter rail overlays the grid's end: keep the last column off its letters
			contentPadding = innerPadding.withoutTop() +
				if (selectedSorting == DomainArtistListType.AlphabeticalByName)
					PaddingValues(end = AlphabeticalScrollerWidth)
				else PaddingValues(),
			verticalArrangement = if (grouped.isEmpty()) {
				Arrangement.Center
			} else if (selectedViewMode == ListViewMode.List) {
				Arrangement.spacedBy(0.dp)
			} else {
				Arrangement.spacedBy(12.dp)
			},
			selectedViewMode = selectedViewMode
		) {
			if (totalArtistCount != 0) {
				item(span = { GridItemSpan(maxLineSpan) }) {
					Row(
						modifier = Modifier
							.background(MaterialTheme.colorScheme.surface)
							.padding(textPadding.withoutTop()),
						verticalAlignment = Alignment.CenterVertically
					) {
						Text(
							pluralStringResource(
								Res.plurals.count_artists,
								totalArtistCount,
								totalArtistCount
							),
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
			}
			if (selectedSorting == DomainArtistListType.AlphabeticalByName) {
				grouped.forEach { (letter, artists) ->
					stickyHeader {
						Row(
							modifier = Modifier
								.background(MaterialTheme.colorScheme.surface)
								.padding(textPadding),
							verticalAlignment = Alignment.CenterVertically
						) {
							Text(
								text = letter.toString(),
								color = MaterialTheme.colorScheme.onSurfaceVariant
							)
						}
					}
					items(artists, { it.id }) { artist ->
						if (selectedViewMode == ListViewMode.Grid) {
							ArtistListScreenGridItem(
								modifier = loakAnimateItem(),
								tab = "artists",
								artist = artist,
								selected = artist == selectedArtist,
								selectedArtistAlbums = selectedArtistAlbums,
								starred = starred,
								onSelect = { onUpdateSelection(artist) },
								onDeselect = { onClearSelection() },
								onSetStarred = { onSetStarred(it) },
								onPlayNext = onPlayNext,
								onAddToQueue = onAddToQueue
							)
						} else {
							ArtistListScreenListItem(
								modifier = loakAnimateItem(),
								artist = artist,
								selected = artist == selectedArtist,
								selectedArtistAlbums = selectedArtistAlbums,
								starred = starred,
								onSelect = { onUpdateSelection(artist) },
								onDeselect = { onClearSelection() },
								onSetStarred = { onSetStarred(it) },
								onPlayNext = onPlayNext,
								onAddToQueue = onAddToQueue
							)
						}
					}
				}
			} else {
				items(data, { it.id }) { artist ->
					if (selectedViewMode == ListViewMode.Grid) {
						ArtistListScreenGridItem(
							modifier = loakAnimateItem(),
							tab = "artists",
							artist = artist,
							selected = artist == selectedArtist,
							selectedArtistAlbums = selectedArtistAlbums,
							starred = starred,
							onSelect = { onUpdateSelection(artist) },
							onDeselect = { onClearSelection() },
							onSetStarred = { onSetStarred(it) },
							onPlayNext = onPlayNext,
							onAddToQueue = onAddToQueue
						)
					} else {
						ArtistListScreenListItem(
							modifier = loakAnimateItem(),
							artist = artist,
							selected = artist == selectedArtist,
							selectedArtistAlbums = selectedArtistAlbums,
							starred = starred,
							onSelect = { onUpdateSelection(artist) },
							onDeselect = { onClearSelection() },
							onSetStarred = { onSetStarred(it) },
							onPlayNext = onPlayNext,
							onAddToQueue = onAddToQueue
						)
					}
				}
			}

			if (grouped.isEmpty()) {
				item(span = { GridItemSpan(maxLineSpan) }) {
					ContentUnavailable(
						icon = Icons.Outlined.Artist,
						label = libraryEmptyLabel(stringResource(Res.string.info_no_artists))
					)
				}
			}
		}
		if (selectedSorting == DomainArtistListType.AlphabeticalByName) {
			AlphabeticalScroller(
				state = gridState,
				headers = headerIndices,
				modifier = Modifier.align(Alignment.TopEnd)
			)
		}
	}
}

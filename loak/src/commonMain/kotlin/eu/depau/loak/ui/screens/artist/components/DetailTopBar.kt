package eu.depau.loak.ui.screens.artist.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.collections.immutable.toPersistentList
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_more
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.MoreVert
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.components.layouts.NestedTopBar
import eu.depau.loak.ui.components.layouts.TopBarButton
import eu.depau.loak.ui.components.sheets.ArtistSheet
import eu.depau.loak.ui.components.sheets.sendFeedbackAction
import eu.depau.loak.ui.core.UiState
import eu.depau.loak.ui.screens.artist.viewmodels.ArtistState
import eu.depau.loak.ui.screens.playlist.dialogs.PlaylistUpdateDialog

@Composable
fun ArtistDetailScreenTopBar(
	scrolled: Boolean,
	artistState: UiState<ArtistState>,
	starred: Boolean? = null,
	onSetStarred: ((Boolean) -> Unit)? = null,
) {
	val state = (artistState as? UiState.Success)?.data
	val alpha by animateFloatAsState(
		if (scrolled) 1f else 0f
	)

	val player = koinInject<MediaPlayerViewModel>()

	var playlistDialogShown by rememberSaveable { mutableStateOf(false) }
	val sendFeedback = sendFeedbackAction()

	if (state != null) {
		NestedTopBar(
			feedbackMenu = false,
			colors = TopAppBarDefaults.topAppBarColors(
				containerColor = MaterialTheme.colorScheme.surface.copy(alpha = alpha)
			),
			title = {
				AnimatedVisibility(
					scrolled,
					enter = scaleIn() + fadeIn(),
					exit = scaleOut() + fadeOut()
				) {
					Text(state.artist.name)
				}
			},
			actions = {
				Box {
					var expanded by remember { mutableStateOf(false) }
					TopBarButton(onClick = { expanded = true }) {
						Icon(
							imageVector = Icons.Outlined.MoreVert,
							contentDescription = stringResource(Res.string.action_more)
						)
					}
					if (expanded) {
						ArtistSheet(
							onDismissRequest = { expanded = false },
							artist = state.artist,
							onPlayNext = {
								state.albums.reversed().forEach { album ->
									player.playNext(album)
								}
							},
							onAddToQueue = {
								state.albums.forEach { album ->
									player.addToQueue(album)
								}
							},
							onAddAllToPlaylist = {
								playlistDialogShown = true
							},
							starred = starred,
							onSetStarred = onSetStarred,
							onSendFeedback = sendFeedback
						)
					}
				}
			}
		)
		if (playlistDialogShown) {
			PlaylistUpdateDialog(
				songs = state.albums.flatMap { it.songs }.toPersistentList(),
				onDismissRequest = { playlistDialogShown = false }
			)
		}
	} else {
		NestedTopBar(title = {})
	}
}

package eu.depau.loak.ui.screens.lyrics.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.depau.loak.domain.models.lyrics.LyricsResult
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_cancel
import eu.depau.loak.generated.resources.action_change_lyrics_provider
import eu.depau.loak.generated.resources.action_karaoke
import eu.depau.loak.generated.resources.action_share_lyrics
import eu.depau.loak.generated.resources.action_sync_lyrics
import eu.depau.loak.generated.resources.info_searching_more_lyrics
import eu.depau.loak.generated.resources.option_lyrics_sources
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Check
import eu.depau.loak.icons.outlined.Close
import eu.depau.loak.icons.outlined.Fullscreen
import eu.depau.loak.icons.outlined.MoreVert
import eu.depau.loak.icons.outlined.Settings
import eu.depau.loak.generated.resources.action_more
import eu.depau.loak.ui.components.layouts.TopBarMenu
import eu.depau.loak.ui.components.sheets.FeedbackMenuItem
import eu.depau.loak.ui.components.sheets.sendFeedbackAction
import eu.depau.loak.ui.util.lyricsProviderLabel
import eu.depau.loak.icons.outlined.Lyrics
import eu.depau.loak.icons.outlined.Share
import eu.depau.loak.icons.outlined.SyncAlt
import org.jetbrains.compose.resources.stringResource

/**
 * The lyrics action buttons. Order is a contract (and a regression victim): provider picker,
 * sync, share, full-screen — a highlighted menu keeps them visible while open. Then the ⋮
 * with Send feedback, in full screen (karaoke) too. The picker is there even with no lyrics,
 * since its menu also opens the lyrics sources.
 */
@Composable
fun LyricsActions(
	providerResults: List<LyricsResult>,
	selectedProviderIndex: Int,
	/** More providers may still add lyrics to the menu. */
	isSearching: Boolean,
	isSelecting: Boolean,
	selectedIndicesSize: Int,
	providerMenuOpen: Boolean,
	onProviderMenuOpenChange: (Boolean) -> Unit,
	onSelectProvider: (Int) -> Unit,
	onOpenSources: () -> Unit,
	onSync: () -> Unit,
	onToggleSelecting: () -> Unit,
	onShare: () -> Unit,
	onFullScreen: (() -> Unit)? = null,
) {
	val canSync = providerResults.getOrNull(selectedProviderIndex)?.isSynced == true && providerResults.isNotEmpty()

	Row {
		if (!isSelecting) {
			Box {
				IconButton(onClick = { onProviderMenuOpenChange(true) }) {
					Icon(
						Icons.Outlined.Lyrics,
						stringResource(Res.string.action_change_lyrics_provider)
					)
				}
				DropdownMenu(
					expanded = providerMenuOpen,
					onDismissRequest = { onProviderMenuOpenChange(false) }
				) {
					providerResults.forEachIndexed { index, result ->
						DropdownMenuItem(
							text = { Text(lyricsProviderLabel(result.providerName)) },
							leadingIcon = {
								if (index == selectedProviderIndex) {
									Icon(
										Icons.Outlined.Check,
										contentDescription = null
									)
								}
							},
							onClick = { onSelectProvider(index) }
						)
					}
					if (isSearching) DropdownMenuItem(
						text = { Text(stringResource(Res.string.info_searching_more_lyrics)) },
						leadingIcon = { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
						enabled = false,
						onClick = {}
					)
					if (providerResults.isNotEmpty() || isSearching) HorizontalDivider()
					DropdownMenuItem(
						text = { Text(stringResource(Res.string.option_lyrics_sources)) },
						leadingIcon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
						onClick = {
							onProviderMenuOpenChange(false)
							onOpenSources()
						}
					)
				}
			}
		}
		if (!isSelecting && canSync) IconButton(onClick = onSync) {
			Icon(Icons.Outlined.SyncAlt, stringResource(Res.string.action_sync_lyrics))
		}
		if (isSelecting) IconButton(onClick = onToggleSelecting) {
			Icon(Icons.Outlined.Close, stringResource(Res.string.action_cancel))
		}
		IconButton(
			onClick = onShare,
			enabled = !isSelecting || selectedIndicesSize > 0
		) {
			Icon(
				if (isSelecting) Icons.Outlined.Check else Icons.Outlined.Share,
				stringResource(Res.string.action_share_lyrics)
			)
		}
		if (onFullScreen != null && !isSelecting) IconButton(onClick = onFullScreen) {
			Icon(Icons.Outlined.Fullscreen, stringResource(Res.string.action_karaoke))
		}
		if (!isSelecting && sendFeedbackAction() != null) {
			TopBarMenu({ IconButton(onClick = it) { Icon(Icons.Outlined.MoreVert, stringResource(Res.string.action_more)) } }) {
				FeedbackMenuItem(it)
			}
		}
	}
}

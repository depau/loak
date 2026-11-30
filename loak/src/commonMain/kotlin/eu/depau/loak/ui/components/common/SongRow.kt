package eu.depau.loak.ui.components.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.info_download_failed
import eu.depau.loak.generated.resources.info_downloaded
import eu.depau.loak.generated.resources.info_explicit
import eu.depau.loak.generated.resources.info_not_available_offline
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.data.database.entities.DownloadEntity
import eu.depau.loak.data.database.entities.DownloadStatus
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.DomainExplicitStatus
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.domain.repositories.SongRepository
import eu.depau.loak.domain.models.settings.ExplicitContentPlayback
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.filled.Star
import eu.depau.loak.icons.outlined.Check
import eu.depau.loak.icons.outlined.DownloadOff
import eu.depau.loak.icons.outlined.Lock
import eu.depau.loak.icons.outlined.Offline
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.components.sheets.SongActionsSheet
import eu.depau.loak.ui.util.InlineExplicitIcon
import eu.depau.loak.ui.util.buildSongInfoString
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.ui.graphics.Shape
import eu.depau.loak.generated.resources.action_add_to_queue
import eu.depau.loak.generated.resources.action_play_next
import eu.depau.loak.icons.outlined.Queue
import eu.depau.loak.icons.outlined.QueuePlayNext
import eu.depau.loak.ui.theme.SmallCoverArtShape

/**
 * A song in a list: tap plays it ([onClick]), long-press opens its [SongActionsSheet], and
 * swiping it ([SongSwipeBox]) queues it, unless the list scrolls sideways ([swipeable] false).
 * [onStarredChange]: see [SongActionsSheet]. [trailingText] ends the row, e.g. when it was played.
 */
@Composable
fun SongRow(
	song: DomainSong,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	download: DownloadEntity? = null,
	swipeable: Boolean = true,
	onStarredChange: (() -> Unit)? = null,
	trailingText: String? = null
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<MediaPlayerViewModel>()
	val playerState by player.uiState.collectAsStateWithLifecycle()

	var sheetOpen by rememberSaveable { mutableStateOf(false) }
	val onLongClick = { sheetOpen = true }
	val songRepository = koinInject<SongRepository>()
	val starredState by remember(song.id) { songRepository.observeSongStarred(song.id) }
		.collectAsState(song.starredAt != null)

	val isCurrentTrack = playerState.currentSong?.id == song.id
	val isExplicit = song.explicitStatus == DomainExplicitStatus.Explicit
		&& preferenceManager.explicitContentPlayback != ExplicitContentPlayback.Allowed
	val maybeUnavailable = !LocalAvailability.current.song(song.id)

	if (swipeable) SongSwipeBox(
		onAddToQueue = { player.addToQueueSingle(song) },
		onPlayNext = { player.playNextSingle(song) },
		modifier = modifier,
		enabled = !isExplicit
	) {
		SongRowContent(
			song, onClick, Modifier.fillMaxWidth(), download, starredState, isCurrentTrack,
			isExplicit, maybeUnavailable, onLongClick, trailingText
		)
	} else {
		SongRowContent(
			song, onClick, modifier, download, starredState, isCurrentTrack, isExplicit,
			maybeUnavailable, onLongClick, trailingText
		)
	}

	SongActionsSheet(
		song = song,
		open = sheetOpen,
		onDismissRequest = { sheetOpen = false },
		onStarredChange = onStarredChange
	)
}

@Composable
private fun SongRowContent(
	song: DomainSong,
	onClick: () -> Unit,
	modifier: Modifier,
	download: DownloadEntity?,
	starredState: Boolean,
	isCurrentTrack: Boolean,
	isExplicit: Boolean,
	maybeUnavailable: Boolean,
	onLongClick: () -> Unit,
	trailingText: String?
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<MediaPlayerViewModel>()
	val playerState by player.uiState.collectAsStateWithLifecycle()

	ListItem(
		modifier = modifier
			.width(400.dp)
			.alpha(if (isExplicit) .5f else 1f)
			.unavailable(maybeUnavailable)
			// long-press (and right click) like every row, over its text too
			.withLongClick(!isExplicit, onLongClick, null)
			.clickable(enabled = !isExplicit, onClick = playOrExplain(song.id, onClick)),
		headlineContent = {
			Text(
				text = buildAnnotatedString {
					append(song.title)
					if (song.explicitStatus == DomainExplicitStatus.Explicit) {
						append(" ")
						appendInlineContent("InlineExplicitIcon")
					}
				},
				inlineContent = InlineExplicitIcon,
				maxLines = 2
			)
		},
		supportingContent = {
			MarqueeText(buildSongInfoString(song))
		},
		leadingContent = {
			CoverArt(
				coverArtId = song.coverArtId,
				modifier = Modifier.size(50.dp),
				shape = SmallCoverArtShape
			)
		},
		trailingContent = {
			Row(verticalAlignment = Alignment.CenterVertically) {
				if (starredState) {
					Icon(
						Icons.Filled.Star,
						null,
						modifier = Modifier.size(16.dp)
					)
					Spacer(Modifier.width(8.dp))
				}
				if (isExplicit) {
					Icon(
						Icons.Outlined.Lock,
						stringResource(Res.string.info_explicit),
						modifier = Modifier.size(20.dp)
					)
					Spacer(Modifier.width(6.dp))
				}
				if (maybeUnavailable) {
					Icon(
						Icons.Outlined.Offline,
						stringResource(Res.string.info_not_available_offline),
						modifier = Modifier.size(20.dp)
					)
					Spacer(Modifier.width(6.dp))
				}
				if (download != null && !isCurrentTrack) {
					when (download.status) {
						DownloadStatus.DOWNLOADING -> {
							CircularProgressIndicator(
								progress = { download.progress },
								modifier = Modifier.size(16.dp),
								strokeWidth = 2.dp
							)
							Spacer(Modifier.width(8.dp))
						}

						DownloadStatus.DOWNLOADED -> {
							Icon(
								Icons.Outlined.Check,
								contentDescription = stringResource(Res.string.info_downloaded),
								modifier = Modifier.size(16.dp),
								tint = MaterialTheme.colorScheme.primary
							)
							Spacer(Modifier.width(8.dp))
						}

						DownloadStatus.FAILED -> {
							Icon(
								Icons.Outlined.DownloadOff,
								contentDescription = stringResource(Res.string.info_download_failed),
								modifier = Modifier.size(16.dp),
								tint = MaterialTheme.colorScheme.error
							)
							Spacer(Modifier.width(8.dp))
						}

						else -> {}
					}
				}
				if (isCurrentTrack) {
					Waveform(
						modifier = Modifier.padding(end = 12.dp),
						isPlaying = !playerState.isPaused
					)
				}
				trailingText?.let {
					Text(
						it,
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}
		}
	)
}

/**
 * A song row's swipe actions: towards the end adds the song to the queue, towards the start
 * plays it next. The row springs back after either; [content] gets the swipe's direction.
 */
@Composable
fun SongSwipeBox(
	onAddToQueue: () -> Unit,
	onPlayNext: () -> Unit,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	shape: Shape = MaterialTheme.shapes.extraSmall,
	content: @Composable (direction: SwipeToDismissBoxValue) -> Unit
) = SwipeActions(
	start = SwipeAction(Icons.Outlined.Queue, stringResource(Res.string.action_add_to_queue), onAddToQueue),
	end = SwipeAction(Icons.Outlined.QueuePlayNext, stringResource(Res.string.action_play_next), onPlayNext),
	modifier = modifier,
	enabled = enabled,
	shape = shape,
	content = content
)

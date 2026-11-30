package eu.depau.loak.ui.components.sheets

import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.domain.manager.AudioMuseManager
import eu.depau.loak.icons.outlined.Flask
import eu.depau.loak.domain.repositories.AlchemyIngredient
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.generated.resources.action_use_in_alchemy
import androidx.compose.runtime.collectAsState
import eu.depau.loak.generated.resources.action_make_a_copy
import eu.depau.loak.icons.outlined.Copy
import eu.depau.loak.ui.screens.playlist.dialogs.CopyPlaylistDialog
import eu.depau.loak.domain.models.PlaylistKind
import eu.depau.loak.ui.components.common.PlaylistBadgedText
import eu.depau.loak.ui.components.common.displayName
import eu.depau.loak.domain.repositories.HomeRepository
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_add_to_playlist
import eu.depau.loak.generated.resources.action_add_to_queue
import eu.depau.loak.generated.resources.action_instant_mix
import eu.depau.loak.generated.resources.action_open_in_discover
import eu.depau.loak.generated.resources.action_play_next
import eu.depau.loak.generated.resources.action_remove_star
import eu.depau.loak.generated.resources.action_share
import eu.depau.loak.generated.resources.action_star
import eu.depau.loak.generated.resources.count_songs
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.data.database.entities.DownloadStatus
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.LidarrManager
import androidx.compose.runtime.produceState
import eu.depau.loak.domain.discover.MusicBrainzClient
import eu.depau.loak.domain.manager.albumFor
import eu.depau.loak.domain.manager.canUserShare
import eu.depau.loak.domain.models.DomainAlbum
import eu.depau.loak.domain.models.DomainAlbumInfo
import eu.depau.loak.domain.models.DomainPlaylist
import eu.depau.loak.domain.models.DomainSongCollection
import eu.depau.loak.icons.Icons
import eu.depau.loak.ui.screens.playlist.dialogs.DeleteRadioDialog
import eu.depau.loak.ui.screens.playlist.dialogs.EditPlaylistSheet
import eu.depau.loak.ui.screens.playlist.dialogs.EditRadioSheet
import eu.depau.loak.generated.resources.action_edit_radio
import eu.depau.loak.generated.resources.action_pause_radio
import eu.depau.loak.generated.resources.action_resume_radio
import eu.depau.loak.generated.resources.info_edit_radio
import eu.depau.loak.icons.filled.Pause
import eu.depau.loak.icons.filled.Play
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import eu.depau.loak.generated.resources.action_edit_playlist
import eu.depau.loak.generated.resources.info_edit_playlist
import eu.depau.loak.generated.resources.info_edit_playlist_delete
import eu.depau.loak.generated.resources.action_reorder_playlist
import eu.depau.loak.icons.outlined.DragHandle
import eu.depau.loak.icons.outlined.Edit
import eu.depau.loak.icons.outlined.Delete
import eu.depau.loak.generated.resources.action_delete_playlist
import eu.depau.loak.generated.resources.action_delete_radio
import eu.depau.loak.generated.resources.info_delete_audiomuse_rebuilt
import eu.depau.loak.icons.filled.Star
import eu.depau.loak.icons.outlined.InstantMix
import eu.depau.loak.icons.outlined.TravelExplore
import eu.depau.loak.icons.outlined.PlaylistAdd
import eu.depau.loak.icons.outlined.Queue
import eu.depau.loak.icons.outlined.QueuePlayNext
import eu.depau.loak.icons.outlined.Share
import eu.depau.loak.icons.outlined.Star
import eu.depau.loak.ui.components.common.CoverArt
import eu.depau.loak.ui.components.common.LocalAvailability
import eu.depau.loak.ui.components.common.MarqueeText
import eu.depau.loak.ui.components.common.RatingRow
import eu.depau.loak.ui.components.dialogs.LinkConfirmationDialog
import eu.depau.loak.ui.theme.SmallCoverArtShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionSheet(
	onDismissRequest: () -> Unit,
	collection: DomainSongCollection?,
	albumInfo: DomainAlbumInfo? = null,
	onDownloadAll: (() -> Unit)? = null,
	onCancelDownloadAll: (() -> Unit)? = null,
	onDeleteDownloadAll: (() -> Unit)? = null,
	downloadStatus: DownloadStatus? = null,
	onShare: (() -> Unit)? = null,
	onPlayNext: (() -> Unit)? = null,
	onAddToQueue: (() -> Unit)? = null,
	onAddAllToPlaylist: (() -> Unit)? = null,
	onViewArtist: (() -> Unit)? = null,
	starred: Boolean? = null,
	onSetStarred: ((Boolean) -> Unit)? = null,
	onDelete: (() -> Unit)? = null,
	rating: Int? = null,
	onSetRating: ((Int) -> Unit)? = null,
	onReorderPlaylist: (() -> Unit)? = null,
	/** After the playlist (or its radio) was edited here. */
	onEdited: () -> Unit = {},
	/** Set only when opened from the page's top-right ⋮. */
	onSendFeedback: (() -> Unit)? = null,
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val sessionManager = koinInject<SessionManager>()
	val player = koinInject<MediaPlayerViewModel>()
	val lidarr = koinInject<LidarrManager>()
	val catalog by lidarr.catalog.collectAsState()
	val colors = ListItemDefaults.colors(
		containerColor = Color.Transparent,
		trailingIconColor = MaterialTheme.colorScheme.onSurface,
		headlineColor = MaterialTheme.colorScheme.onSurface
	)
	var linkToOpen by rememberSaveable { mutableStateOf<String?>(null) }
	var editing by rememberSaveable { mutableStateOf(false) }
	var copying by rememberSaveable { mutableStateOf(false) }
	var editingRadio by rememberSaveable { mutableStateOf(false) }
	var deletingRadio by rememberSaveable { mutableStateOf(false) }
	val scope = rememberCoroutineScope()
	// only the owner can rename it; playlists shared by others are read-only
	val editablePlaylist = (collection as? DomainPlaylist)
		?.takeIf { it.owner == sessionManager.username }
	val playlistName = (collection as? DomainPlaylist)?.displayName()
	val audioMuse = koinInject<AudioMuseManager>()
	val audioMuseInfo by audioMuse.info.collectAsState()
	val radios by audioMuse.radios.collectAsState()
	// edited in its own sheet: AudioMuse-AI refills the playlist, the name follows the radio's
	val radio = (collection as? DomainPlaylist)?.let { p -> radios.find { it.name == p.name } }
	val backStack = LocalNavStack.current
	// offline, what needs the server is greyed out; starring, rating, downloading, deleting and
	// playlist edits are queued
	val online = LocalAvailability.current.online
	val playable = collection != null && LocalAvailability.current.collection(collection.id)
	val album = collection as? DomainAlbum
	val musicBrainz = koinInject<MusicBrainzClient>()
	// libraries tag the release; Lidarr's albums are its group
	val release = albumInfo?.musicBrainzId ?: album?.musicBrainzId
	val releaseGroup by produceState<String?>(null, release) {
		if (lidarr.isConfigured) value = release?.let { musicBrainz.releaseGroupOfRelease(it) }
	}
	val lidarrUrl = album?.let {
		lidarr.albumUrl(catalog.albumFor(releaseGroup ?: release, it.name, it.artistName), releaseGroup)
	}

	// the edit sheets and the delete dialog replace this one rather than stacking on top
	if (!editing && !copying && !editingRadio && !deletingRadio) ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		menuOnWideWindows = true,
		contentWindowInsets = {
			BottomSheetDefaults.modalWindowInsets.add(
				WindowInsets(
					left = 8.dp,
					right = 8.dp
				)
			)
		}
	) {
		Spacer(Modifier.height(16.dp))

		ListItem(
			leadingContent = {
				CoverArt(
					coverArtId = collection?.coverArtId,
					modifier = Modifier.size(50.dp),
					shape = SmallCoverArtShape
				)
			},
			headlineContent = { MarqueeText(playlistName?.display ?: collection?.name.orEmpty()) },
			supportingContent = {
				PlaylistBadgedText(playlistName?.kind ?: PlaylistKind.Regular) {
				val details = listOfNotNull(
					(collection as? DomainPlaylist)?.comment,
					(collection as? DomainAlbum)?.genre,
					(collection as? DomainAlbum)?.year,
					collection?.songCount?.let {
						pluralStringResource(Res.plurals.count_songs, it, it)
					}
				).joinToString(" • ")
				val linkStyles = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
				MarqueeText(buildAnnotatedString {
					(collection as? DomainAlbum)?.artistName?.let { artist ->
						if (onViewArtist != null) withLink(
							LinkAnnotation.Clickable("artist", linkStyles) {
								onDismissRequest()
								onViewArtist()
							}
						) { append(artist) } else append(artist)
						if (details.isNotEmpty()) append(" • ")
					}
					append(details)
				})
				}
			},
			colors = colors
		)
		if (rating != null && onSetRating != null && preferenceManager.enableRatings) {
			RatingRow(
				rating = rating,
				setRating = onSetRating
			)
			Spacer(Modifier.height(14.dp))
		}

		val hasSongs = !collection?.songs.isNullOrEmpty()
		SheetActionBar(
			listOfNotNull(
				onPlayNext?.let { playNext ->
					SheetAction(
						stringResource(Res.string.action_play_next),
						Icons.Outlined.QueuePlayNext,
						{ playNext(); onDismissRequest() },
						enabled = hasSongs && playable
					)
				},
				onAddToQueue?.let { addToQueue ->
					SheetAction(
						stringResource(Res.string.action_add_to_queue),
						Icons.Outlined.Queue,
						{ addToQueue(); onDismissRequest() },
						enabled = hasSongs && playable
					)
				},
				if (starred != null && onSetStarred != null) SheetAction(
					stringResource(if (starred) Res.string.action_remove_star else Res.string.action_star),
					if (starred) Icons.Filled.Star else Icons.Outlined.Star,
					{ onSetStarred(!starred); onDismissRequest() },
					checked = starred
				) else null,
				downloadAction(
					downloadStatus,
					onDownload = onDownloadAll,
					onCancel = onCancelDownloadAll,
					onDelete = onDeleteDownloadAll,
					onDismissRequest = onDismissRequest,
					enabled = hasSongs
				),
				if (onShare != null && sessionManager.canUserShare()) SheetAction(
					stringResource(Res.string.action_share),
					Icons.Outlined.Share,
					{ onShare(); onDismissRequest() },
					enabled = online
				) else null
			)
		)

		Column(Modifier.verticalScroll(rememberScrollState())) {
			SheetRows(listOfNotNull(
				onAddAllToPlaylist?.let { addToPlaylist ->
					SheetRow(
						stringResource(Res.string.action_add_to_playlist),
						Icons.Outlined.PlaylistAdd,
						{ addToPlaylist(); onDismissRequest() },
						enabled = hasSongs
					)
				},
				// getSimilarSongs takes album ids, not playlist ones
				if (collection is DomainAlbum) SheetRow(
					stringResource(Res.string.action_instant_mix),
					Icons.Outlined.InstantMix,
					{
						player.playInstantMix(collection.id, collection.name ?: "")
						onDismissRequest()
					},
					enabled = online
				) else null,
				// Discover's album page lists the songs the library lacks, and adds them
				if (album != null && lidarr.discoverShown && (album.name != null || releaseGroup != null)) SheetRow(
					stringResource(Res.string.action_open_in_discover),
					Icons.Outlined.TravelExplore,
					{
						onDismissRequest()
						// leaving the sheet for a screen underneath closes the player, if it's up
						backStack.remove(Screen.NowPlaying)
						// Lidarr's albums are release groups: the one already resolved, else title+artist
						backStack.add(
							Screen.DiscoverAlbum(mbid = releaseGroup, title = album.name, artist = album.artistName)
						)
					}
				) else null,
				if (collection is DomainPlaylist && audioMuseInfo != null) SheetRow(
					stringResource(Res.string.action_use_in_alchemy),
					Icons.Outlined.Flask,
					{
						backStack.add(Screen.Alchemy(AlchemyIngredient(collection.id, AlchemyIngredient.Type.Playlist, playlistName?.display ?: collection.name.orEmpty())))
						onDismissRequest()
					},
					enabled = online
				) else null,
				collection?.let { HomeRepository.keyOf(it) }?.let { speedDialPinRow(it, onDismissRequest) }
			))

			SheetRows(listOfNotNull(
				if (editablePlaylist != null && onReorderPlaylist != null) SheetRow(
					stringResource(Res.string.action_reorder_playlist),
					Icons.Outlined.DragHandle,
					{
						onDismissRequest()
						onReorderPlaylist()
					}
				) else null,
				if (editablePlaylist != null && radio == null) SheetRow(
					stringResource(Res.string.action_edit_playlist),
					Icons.Outlined.Edit,
					{ editing = true },
					supporting = stringResource(
						if (onDelete != null) Res.string.info_edit_playlist_delete else Res.string.info_edit_playlist
					),
					opensPage = true
				) else null,
				if (radio != null) SheetRow(
					stringResource(Res.string.action_edit_radio),
					Icons.Outlined.Edit,
					{ editingRadio = true },
					supporting = stringResource(Res.string.info_edit_radio),
					opensPage = true,
					enabled = online
				) else null,
				// stays open: the row turns into its opposite
				if (radio != null) SheetRow(
					stringResource(
						if (radio.enabled) Res.string.action_pause_radio else Res.string.action_resume_radio
					),
					if (radio.enabled) Icons.Filled.Pause else Icons.Filled.Play,
					{
						scope.launch {
							runCatching { audioMuse.updateRadio(radio.copy(enabled = !radio.enabled)) }
						}
					},
					enabled = online
				) else null,
				if (collection is DomainPlaylist) SheetRow(
					stringResource(Res.string.action_make_a_copy),
					Icons.Outlined.Copy,
					{ copying = true }
				) else null,
				if (editablePlaylist != null && onDelete != null) SheetRow(
					stringResource(
						if (radio != null) Res.string.action_delete_radio
						else Res.string.action_delete_playlist
					),
					Icons.Outlined.Delete,
					{
						// a radio's recipe can't be made again: confirmed first
						if (radio != null) deletingRadio = true
						else {
							onDismissRequest()
							onDelete()
						}
					},
					// a radio stops when deleted; AudioMuse-AI makes these again on its next run
					supporting = playlistName?.kind?.takeIf { it.isRebuilt && it != PlaylistKind.AudioMuseRadio }
						?.let { stringResource(Res.string.info_delete_audiomuse_rebuilt) },
					destructive = true
				) else null
			))

			SheetLinks(
				lastFmUrl = albumInfo?.lastFmUrl,
				// album info is empty without the server's metadata agents; the album's own id still holds
				musicBrainzUrl = (albumInfo?.musicBrainzId ?: (collection as? DomainAlbum)?.musicBrainzId)
					?.let { "https://musicbrainz.org/release/$it" },
				lidarrUrl = lidarrUrl,
				onOpen = { linkToOpen = it }
			)
			FeedbackSheetRow(onSendFeedback, onDismissRequest)
		}
	}

	if (editing && editablePlaylist != null) {
		EditPlaylistSheet(
			playlist = editablePlaylist,
			// only the owner can delete it, and only they can edit it
			onDelete = onDelete,
			onSaved = onEdited,
			onDismissRequest = {
				editing = false
				onDismissRequest()
			}
		)
	}

	if (editingRadio && radio != null && collection is DomainPlaylist) {
		EditRadioSheet(
			playlist = collection,
			radio = radio,
			onSaved = onEdited,
			onDelete = onDelete,
			onDismissRequest = {
				editingRadio = false
				onDismissRequest()
			}
		)
	}

	if (deletingRadio && radio != null) {
		DeleteRadioDialog(
			name = radio.name,
			onConfirm = {
				onDismissRequest()
				onDelete?.invoke()
			},
			onDismissRequest = onDismissRequest
		)
	}

	if (copying && collection is DomainPlaylist) {
		CopyPlaylistDialog(
			playlist = collection,
			onDismissRequest = {
				copying = false
				onDismissRequest()
			}
		)
	}

	if (linkToOpen != null) {
		LinkConfirmationDialog(
			linkToOpen = linkToOpen!!,
			onDismissRequest = { linkToOpen = null }
		)
	}
}

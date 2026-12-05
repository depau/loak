package eu.depau.loak.ui.navigation

import eu.depau.loak.domain.repositories.AlchemyIngredient
import eu.depau.loak.ui.screens.playlist.components.PlaylistKindFilter
import eu.depau.loak.ui.screens.library.DownloadsTab
import androidx.compose.runtime.Immutable
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import eu.depau.loak.domain.models.DomainAlbumListType
import eu.depau.loak.domain.models.DomainArtistListType
import eu.depau.loak.domain.models.DomainSongListType
import eu.depau.loak.ui.screens.discover.DiscoverListType
import eu.depau.loak.ui.screens.search.SearchCategory

@Immutable
@Serializable
sealed interface Screen : NavKey {

	// tabs
	@Immutable
	@Serializable
	data class Home(
		val nested: Boolean = false
	) : Screen

	@Immutable
	@Serializable
	data class Starred(
		val nested: Boolean = false,
		val listType: DomainArtistListType = DomainArtistListType.AlphabeticalByName
	) : Screen

	@Immutable
	@Serializable
	data class PlaylistList(
		val nested: Boolean = false,
		val kind: PlaylistKindFilter = PlaylistKindFilter.All
	) : Screen

	@Immutable
	@Serializable
	data class ArtistList(
		val nested: Boolean = false,
		/** Null: the remembered sort. */
		val listType: DomainArtistListType? = null
	) : Screen

	@Immutable
	@Serializable
	data class AlbumList(
		val nested: Boolean = false,
		/** Null: the remembered sort. */
		val listType: DomainAlbumListType? = null
	) : Screen

	@Immutable
	@Serializable
	data class GenreList(
		val nested: Boolean = false
	) : Screen

	@Immutable
	@Serializable
	data class GenreDetail(
		val genreName: String
	) : Screen

	@Immutable
	@Serializable
	data class SongList(
		val nested: Boolean = false,
		/** Null: the remembered sort. */
		val listType: DomainSongListType? = null
	) : Screen

	@Immutable
	@Serializable
	data object Library : Screen

	@Immutable
	@Serializable
	data class Alchemy(val seed: AlchemyIngredient? = null) : Screen

	@Immutable
	@Serializable
	data class AskAI(val prompt: String = "") : Screen

	@Immutable
	@Serializable
	data class DescribeMix(val prompt: String = "") : Screen

	@Immutable
	@Serializable
	data object SongPath : Screen

	@Immutable
	@Serializable
	data object Explore : Screen

	@Immutable
	@Serializable
	data object Discover : Screen

	@Immutable
	@Serializable
	data class DiscoverSearch(val query: String = "") : Screen

	/** An album the library doesn't have, by Deezer id or else by [title] and [artist]. */
	@Immutable
	@Serializable
	data class DiscoverAlbum(
		val deezerId: Long? = null,
		val mbid: String? = null,
		val title: String? = null,
		val artist: String? = null
	) : Screen

	/** An artist the library doesn't have, by Deezer id or else by [name]. */
	@Immutable
	@Serializable
	data class DiscoverArtist(
		val deezerId: Long? = null,
		val mbid: String? = null,
		val name: String? = null
	) : Screen

	/** One Discover shelf in full: its chart, fresh releases, similar artists or genre songs. */
	@Immutable
	@Serializable
	data class DiscoverList(val type: DiscoverListType) : Screen

	@Immutable
	@Serializable
	data object LidarrQueue : Screen

	@Immutable
	@Serializable
	data class Mood(val mood: AlchemyIngredient) : Screen

	@Immutable
	@Serializable
	data object SoundMap : Screen

	@Immutable
	@Serializable
	data class Downloads(val tab: DownloadsTab = DownloadsTab.Playlists) : Screen

	@Immutable
	@Serializable
	data class RadioList(
		val nested: Boolean = false
	) : Screen

	// misc
	@Immutable
	@Serializable
	data object Login : Screen

	/** The setup wizard's last page, right after logging in. */
	@Immutable
	@Serializable
	data object SetupFeatures : Screen

	/** Shown over the app once when it gained features this user was never shown; [features] are ids. */
	@Immutable
	@Serializable
	data class WhatsNew(val features: List<String>) : Screen

	@Immutable
	@Serializable
	data class ImageView(
		val coverArtId: String,
		val title: String,
		val sharedTransitionKey: String
	) : Screen

	@Immutable
	@Serializable
	data object NowPlaying : Screen

	/** What was listened to lately, over a day, week, month, year or all of it. */
	@Immutable
	@Serializable
	data object Recap : Screen

	/** Song by song, what was listened to, newest first. */
	@Immutable
	@Serializable
	data object History : Screen

	@Immutable
	@Serializable
	data object PlaybackSpeed : Screen

	@Immutable
	@Serializable
	data class CollectionDetail(
		val collectionId: String,
		val tab: String
	) : Screen

	@Immutable
	@Serializable
	data class SongDetailSheet(val songId: String, val coverArtId: String? = null) : Screen

	@Immutable
	@Serializable
	data class SongDetailScreen(val songId: String, val coverArtId: String? = null) : Screen

	@Immutable
	@Serializable
	data class Search(
		val nested: Boolean = false,
		val category: SearchCategory = SearchCategory.ALL
	) : Screen

	@Immutable
	@Serializable
	data object ShareList : Screen

	@Immutable
	@Serializable
	data class ArtistDetail(val artist: String) : Screen

	// settings
	@Immutable
	@Serializable
	sealed interface Settings : Screen {
		@Immutable
		@Serializable
		data object Root : Settings

		@Immutable
		@Serializable
		data object Appearance : Settings

		@Immutable
		@Serializable
		data object Playback : Settings

		@Immutable
		@Serializable
		data object Server : Settings

		@Immutable
		@Serializable
		data object Advanced : Settings

		@Immutable
		@Serializable
		data object Tabs : Settings

		@Immutable
		@Serializable
		data object Player : Settings

		@Immutable
		@Serializable
		data object About : Settings

		@Immutable
		@Serializable
		data object DataStorage : Settings

		@Immutable
		@Serializable
		data object NetworkStats : Settings

		@Immutable
		@Serializable
		data object Sound : Settings

		@Immutable
		@Serializable
		data object Transcoding : Settings

		@Immutable
		@Serializable
		data object CustomHeaders : Settings

		@Immutable
		@Serializable
		data object Logs : Settings

		@Immutable
		@Serializable
		data object Equaliser : Settings

		@Immutable
		@Serializable
		data object AudioMuse : Settings

		@Immutable
		@Serializable
		data object AudioMuseConnect : Settings

		@Immutable
		@Serializable
		data object AudioMuseCustomHeaders : Settings

		@Immutable
		@Serializable
		data object Lidarr : Settings

		@Immutable
		@Serializable
		data object LidarrConnect : Settings

		@Immutable
		@Serializable
		data object LidarrCustomHeaders : Settings

		@Immutable
		@Serializable
		data object ListenBrainz : Settings

		@Immutable
		@Serializable
		data object ListeningHistory : Settings

		/** Connecting the history source [source] ("koito", "lastfm", "listenbrainz"). */
		@Immutable
		@Serializable
		data class HistorySourceConnect(val source: String) : Settings

		@Immutable
		@Serializable
		data object DiscoverSearch : Settings

		@Immutable
		@Serializable
		data object Integrations : Settings

		@Immutable
		@Serializable
		data object ChangeServer : Settings

		/** Backup & transfer: Restore or Create. */
		@Immutable
		@Serializable
		data object Backup : Settings
	}

	/**
	 * The rest of Backup & transfer. The keys carry nothing but where the user is: the backup
	 * itself stays in memory ([eu.depau.loak.ui.screens.backup.BackupSession]), never in the
	 * saved back stack. Reached from Settings (beside the settings list) or, on a fresh
	 * install, from the setup wizard's first page (wizard look, no list beside it).
	 */
	@Immutable
	@Serializable
	sealed interface Backup : Screen {
		/** What to transfer, and the two ways to hand it over. */
		@Immutable
		@Serializable
		data object Create : Backup

		/** The QR code, concealed until shown. */
		@Immutable
		@Serializable
		data object Qr : Backup

		/** Scan a code or choose a file. */
		@Immutable
		@Serializable
		data object Restore : Backup

		@Immutable
		@Serializable
		data object Scan : Backup

		/** A protected file's password, before anything is read. */
		@Immutable
		@Serializable
		data object Password : Backup

		/** What the backup holds, what to restore, and the one button that changes anything. */
		@Immutable
		@Serializable
		data object Review : Backup
	}
}

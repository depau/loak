package eu.depau.loak.domain.manager

import com.materialkolor.PaletteStyle
import eu.depau.loak.domain.manager.base.BasePreferenceManager
import eu.depau.loak.di.SENTRY_ENABLED_KEY
import eu.depau.loak.di.setCrashReportingEnabled
import eu.depau.loak.domain.models.DomainArtistListType
import eu.depau.loak.domain.models.DomainPlaylistListType
import eu.depau.loak.domain.models.lyrics.LyricsConfig
import eu.depau.loak.domain.models.settings.BottomBarCollapseMode
import eu.depau.loak.domain.models.settings.CoverArtQuality
import eu.depau.loak.domain.models.settings.CoverArtTapAction
import eu.depau.loak.domain.models.settings.ExplicitContentPlayback
import eu.depau.loak.domain.models.settings.ListViewMode
import eu.depau.loak.domain.models.settings.MiniPlayerStyle
import eu.depau.loak.domain.models.settings.NowPlayingBackgroundStyle
import eu.depau.loak.domain.models.settings.NavbarConfig
import eu.depau.loak.domain.models.settings.NowPlayingSliderStyle
import eu.depau.loak.domain.models.settings.OfflineMode
import eu.depau.loak.domain.models.settings.QueueInfoType
import eu.depau.loak.domain.models.settings.QuickPicksDecay
import eu.depau.loak.domain.models.settings.ReplayGainMode
import eu.depau.loak.domain.models.settings.StartupQueue
import eu.depau.loak.domain.models.settings.StreamingQuality
import eu.depau.loak.domain.models.settings.Theme
import eu.depau.loak.domain.models.settings.ThemeMode
import com.russhwolf.settings.Settings as KmpSettings
import eu.depau.loak.di.recordPiiServer
import eu.depau.loak.di.recordPiiHeaders
import eu.depau.loak.di.recordPiiIdentifier

class PreferenceManager(
	settings: KmpSettings,
	checkForUpdatesByDefault: Boolean = true,
) : BasePreferenceManager(settings) {
    var queueInfoType by (preference(QueueInfoType.Full))
	var nowPlayingBackgroundStyle by preference(NowPlayingBackgroundStyle.Dynamic)
	var swipeToSkip by preference(true)
	/** The queue side pane on wide windows and beside the player, kept across launches. */
	var queuePaneOpen by preference(true)
	var coverArtQuality by preference(CoverArtQuality.High)
	var enableRatings by preference(false)
	var lyricsAutoscroll by preference(true)
	var lyricsKeepAlive by preference(true)
	var lyricsBlur by preference(true)
	var lyricsBrightInactive by preference(false)
	var enableScrobbling by preference(true)
	var scrobblePercentage by preference(.5f)
	var replayGainMode by preference(ReplayGainMode.Dynamic)
	var rgAmpGain by preference(0f)
	var ampGain by preference(0f)
	var gaplessPlayback by preference(true)
	var audioOffload by preference(false)

	// TODO: better names and strings for these transcoding settings
	var streamingQualityWifi by preference(StreamingQuality.Lossless)
	// lossless over mobile data is ~5-10x the bytes; opt-in only, like every major service
	var streamingQualityCellular by preference(StreamingQuality.High)
	var isAdvancedTranscodingActive by preference(false)
	var customMaxBitrateWifi by preference(0)
	var customMaxBitrateCellular by preference(0)
	var customFormatWifi by preference("")
	var customFormatCellular by preference("")

	// keys kept from when downloads had a Wi-Fi and a mobile data quality
	var downloadQuality by preference("downloadQualityWifi", StreamingQuality.Lossless)
	var isAdvancedDownloadTranscodingActive by preference(false)
	var customDownloadMaxBitrate by preference("customDownloadMaxBitrateWifi", 0)
	var customDownloadFormat by preference("customDownloadFormatWifi", "")
	/** Off: downloads wait for Wi-Fi (an unmetered network). */
	var downloadOverCellular by preference(false)

	/**
	 * Besides [downloadOverCellular]: let downloads also use a roaming connection. Gated behind
	 * [android.net.NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING]/Network.framework's
	 * [nw_path_is_expensive]-adjacent flag; no extra permission is needed on either platform.
	 */
	var downloadOverRoaming by preference(false)

	/**
	 * Only download while the device is charging (a "don't wear the battery" guard). Off by
	 * default: downloads run whenever the other conditions allow it. On Android this also adds
	 * [androidx.work.Constraints.Builder.setRequiresCharging] to the download worker's wake-ups.
	 */
	var downloadOnlyWhileCharging by preference(false)

	var nowPlayingSongInfo by preference(true)
	var nowPlayingSliderStyle by preference(NowPlayingSliderStyle.Yoyo)
	var nowPlayingCoverArtAction by preference(CoverArtTapAction.TogglePlayback)
	var customHeaders by piiPreference("", ::recordPiiHeaders)
	/** Shown on other devices as where a synced queue came from; blank = the system name. */
	var deviceName by piiPreference("", ::recordPiiIdentifier)
	private var crashReportingPref by preference(SENTRY_ENABLED_KEY, true)
	/** Send crash reports to Sentry; default on (opt-out). Takes effect immediately. */
	var crashReportingEnabled: Boolean
		get() = crashReportingPref
		set(value) {
			crashReportingPref = value
			setCrashReportingEnabled(value)
		}
	// The delegate reads an existing value first and only uses this default when the key is absent.
	var checkForUpdates by preference(checkForUpdatesByDefault)
	/** Shaking the phone opens the feedback sheet (Android, iOS). */
	var shakeToSendFeedback by preference(true)
	var explicitContentPlayback by preference(ExplicitContentPlayback.Allowed)
	var autoFillQueue by preference(true)
	/** Save the queue to the server as playback goes, for the user's other devices. */
	var queueSyncEnabled by preference(true)
	/** When the queue was last pushed to the server, epoch ms; keeps an idle device from being
	 *  mistaken for a fresh one and having a foreign queue adopted over it. */
	var lastQueueSyncMs by preference(0L)
	var startupQueue by preference(StartupQueue.Server)
	var startupPlaylistId by preference("")
	/** Id of the playlist songs were last saved to; "Add to playlist" goes straight there. */
	var lastPlaylistId by preference("")

	/** Tidy names, badges and warnings for AudioMuse-AI's playlists. */
	var audioMuseIntegration by preference(true)

	/** AudioMuse-AI's shelves on Home: Made for you, radios, moods, Make something new. */
	var audioMuseHome by preference(true)

	/** Describe a mix and search by sound. */
	var audioMuseDescribe by preference(true)

	/** Ask AI for a playlist (when AudioMuse-AI has an AI service). */
	var audioMuseAskAi by preference(true)

	/** Smart playlist tools (create, edit, rules) on servers that support them. */
	var smartPlaylistsEnabled by preference(true)

	/**
	 * Which optional features the user has been shown, as [Feature] ids, comma-separated. Empty
	 * until the wizard's last page or the "New in Lo'ak" page is first dismissed.
	 */
	var featuresSeen by preference("")

	/** Before [featuresSeen]: how many versions of the integrations list the user had seen. */
	val integrationsSeen by preference(0)

	// AudioMuse-AI's own API; an empty address means not connected
	var audioMuseUrl by piiPreference("") { recordPiiServer("audiomuse", it) }
	var audioMuseUsername by piiPreference("", ::recordPiiIdentifier)
	var audioMusePassword by piiPreference("", ::recordPiiIdentifier)
	var audioMuseToken by piiPreference("", ::recordPiiIdentifier)
	/** Extra HTTP headers for AudioMuse-AI calls, one "Key:Value" per line. */
	var audioMuseCustomHeaders by piiPreference("", ::recordPiiHeaders)
	/** Also send the server's customHeaders with AudioMuse-AI calls, on top of audioMuseCustomHeaders. */
	var audioMuseInheritServerHeaders by preference(false)

	// Lidarr's own API; an empty address means not connected
	var lidarrUrl by piiPreference("") { recordPiiServer("lidarr", it) }
	var lidarrApiKey by piiPreference("", ::recordPiiIdentifier)
	/** Extra HTTP headers for Lidarr calls, one "Key:Value" per line. */
	var lidarrCustomHeaders by piiPreference("", ::recordPiiHeaders)
	/** Also send the server's customHeaders with Lidarr calls, on top of lidarrCustomHeaders. */
	var lidarrInheritServerHeaders by preference(false)
	/** The Lidarr root folder and quality profile picked last time; ""/-1 = not chosen yet. */
	var lidarrLastRootFolder by preference("")
	var lidarrLastQualityProfileId by preference(-1)
	/** Show the Discover tab (the whole Lidarr integration) in the navigation. */
	var discoverTabEnabled by preference(true)

	/** Query Deezer for Discover search; off = MusicBrainz fallback (M6) with no previews. */
	var deezerEnabled by preference(true)
	/** Whether the one-time "queries go to Deezer" notice has been dismissed. */
	var deezerSearchNoticeDismissed by preference(false)
	/** Shared search history, newest first, stored under Discover's legacy key. */
	private var storedSearchHistory by preference("discoverRecentSearches", "")

	val searchHistory: List<String>
		get() = storedSearchHistory.lines().filter { it.isNotBlank() }

	fun addSearchHistory(query: String) {
		val normalized = query.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ').trim()
		if (normalized.isBlank()) return
		storedSearchHistory = (listOf(normalized) +
			searchHistory.filterNot { it.equals(normalized, ignoreCase = true) })
			.take(10).joinToString("\n")
	}

	fun removeSearchHistory(query: String) {
		storedSearchHistory = searchHistory.filterNot { it.equals(query, ignoreCase = true) }.joinToString("\n")
	}

	fun clearSearchHistory() {
		storedSearchHistory = ""
	}
	/** Chart country chosen in the Discover country picker; "" = automatic (Deezer `/infos`). */
	var discoverChartCountry by preference("")

	/** ListenBrainz username for "Made for you" playlists; "" = not set. */
	var listenBrainzUsername by piiPreference("", ::recordPiiIdentifier)

	/**
	 * Where Lo'ak reads listening history from beyond this device: "listenbrainz", "koito",
	 * "lastfm", or "" for nothing but its own play log.
	 */
	var listeningHistorySource by preference("")

	/** Koito instance base URL (e.g. `https://koito.example.org`) and its API key; "" = not set. */
	var koitoUrl by piiPreference("") { recordPiiServer("koito", it) }
	var koitoApiKey by piiPreference("", ::recordPiiIdentifier)

	/** Last.fm username to read scrobbles from; "" = not set. */
	var lastFmUsername by piiPreference("", ::recordPiiIdentifier)

	/**
	 * How long it takes a song's weight in Quick picks to halve: the "cooling" knob. A long
	 * half-life keeps recently played songs on the list, a short one gets them out of the way.
	 */
	var quickPicksDecay by preference(QuickPicksDecay.Medium)

	/** In-app volume, where the platform has no hardware volume keys (web). */
	var playerVolume by preference(1f)

	// navigation bar settings
	var bottomBarCollapseMode by preference(BottomBarCollapseMode.Never)
	var miniPlayerStyle by preference(MiniPlayerStyle.Detached)
	internal var navbarConfigText by preference(NavbarConfig.KEY, "")

	// The lyrics editor and repository read this same value from Settings on demand.
	internal var lyricsConfigText: String
		get() = settings.getString(LyricsConfig.KEY, "")
		set(value) = settings.putString(LyricsConfig.KEY, value)

	// theme related settings
	var theme by preference(Theme.Dynamic)
	var themeMode by preference(ThemeMode.System)
	var dynamicTheming by preference(true)
	private var pickedPaletteStyle by preference("paletteStyle", PaletteStyle.TonalSpot)
	// a style saved by a version that had no per-theme styles was picked
	private var paletteStylePicked by preference(settings.hasKey("paletteStyle"))

	/** The color style in use: the one picked since the theme was, or [theme]'s own. */
	fun paletteStyle(theme: Theme) = if (paletteStylePicked) pickedPaletteStyle else theme.style

	internal var customPaletteStyle: PaletteStyle?
		get() = pickedPaletteStyle.takeIf { paletteStylePicked }
		set(value) {
			if (value == null) paletteStylePicked = false else pickPaletteStyle(value)
		}

	fun pickPaletteStyle(style: PaletteStyle) {
		pickedPaletteStyle = style
		paletteStylePicked = true
	}

	/** Wears [theme] in its own color style, forgetting a picked one. */
	fun pickTheme(theme: Theme) {
		this.theme = theme
		paletteStylePicked = false
	}

	// Lo'ak's blue (#415F91)
	var paletteAccentH by preference(218f)

	// sync related settings
	var lastFullSyncTime by preference(0L)
	// getScanStatus count at the last successful full pull, -1 = unknown
	var lastScanCount by preference(-1)

	/** Notify when a library sync finds albums added since the last one. */
	var newAlbumsNotifications by preference(false)
	/** The add date of the newest album the last "new albums" notification covered (0 = never). */
	var lastNewAlbumsNotifiedAt by preference(0L)

	// sorting/view mode preferences
	var albumListViewMode by preference(ListViewMode.Grid)
	var playlistListViewMode by preference(ListViewMode.List)
	var artistListViewMode by preference(ListViewMode.List)

	// the library lists' last chosen sort; album/song sorts are JSON, blank = the default
	var albumSorting by preference("")
	var albumSortReversed by preference(false)
	var songSorting by preference("")
	var songSortReversed by preference(false)
	var artistSorting by preference(DomainArtistListType.AlphabeticalByName)
	var playlistSorting by preference(DomainPlaylistListType.Name)
	var playlistSortReversed by preference(false)

	// these values are bitmasks of `DomainFilter`
	var albumFilters by preference(0)
	var songFilters by preference(0)
	var artistFilters by preference(0)
	var playlistFilters by preference(0)

	fun getPlaylistSongsReversed(playlistId: String): Boolean =
		settings.getBoolean("playlist_reversed_$playlistId", defaultValue = true)

	fun setPlaylistSongsReversed(playlistId: String, reversed: Boolean) {
		settings.putBoolean("playlist_reversed_$playlistId", reversed)
	}

	fun customHeadersMap(): Map<String, String> = customHeadersMap(customHeaders)

	/** Parses a newline-separated list of `Key:Value` lines into a headers map. */
	fun customHeadersMap(raw: String): Map<String, String> = buildMap {
		for (line in raw.lines()) {
			val parts = line.split(":", limit = 2)
			if (parts.size < 2) continue

			val rawKey = parts[0]
			val rawValue = parts[1]

			val key = rawKey.trim()
			val value = rawValue.trim()
			if (key.isNotEmpty() && value.isNotEmpty()) put(key, value)
		}
	}

	var offlineMode by preference(OfflineMode.Auto)

	// streamed songs kept on disk (AudioStore); downloads don't count towards the limit
	var audioCacheEnabled by preference(true)
	var audioCacheMaxBytes by preference(2L * 1024 * 1024 * 1024)

	/** How many songs past the current one are fetched ahead while playing, per network class. */
	var prefetchReadAheadWifi by preference(3)
	var prefetchReadAheadMobile by preference(3)
	var prefetchReadAheadRoaming by preference(1)
}

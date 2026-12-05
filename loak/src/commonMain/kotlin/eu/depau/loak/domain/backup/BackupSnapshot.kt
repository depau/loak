package eu.depau.loak.domain.backup

import com.materialkolor.PaletteStyle
import eu.depau.loak.data.database.entities.DownloadCollectionType
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.DomainArtistListType
import eu.depau.loak.domain.models.DomainPlaylistListType
import eu.depau.loak.domain.models.lyrics.LyricsConfig
import eu.depau.loak.domain.models.settings.BottomBarCollapseMode
import eu.depau.loak.domain.models.settings.CoverArtQuality
import eu.depau.loak.domain.models.settings.CoverArtTapAction
import eu.depau.loak.domain.models.settings.ExplicitContentPlayback
import eu.depau.loak.domain.models.settings.EqualiserConfig
import eu.depau.loak.domain.models.settings.ListViewMode
import eu.depau.loak.domain.models.settings.MiniPlayerStyle
import eu.depau.loak.domain.models.settings.NavbarConfig
import eu.depau.loak.domain.models.settings.NavbarTab
import eu.depau.loak.domain.models.settings.NowPlayingBackgroundStyle
import eu.depau.loak.domain.models.settings.NowPlayingSliderStyle
import eu.depau.loak.domain.models.settings.QueueInfoType
import eu.depau.loak.domain.models.settings.QuickPicksDecay
import eu.depau.loak.domain.models.settings.ReplayGainMode
import eu.depau.loak.domain.models.settings.StartupQueue
import eu.depau.loak.domain.models.settings.StreamingQuality
import eu.depau.loak.domain.models.settings.Theme
import eu.depau.loak.domain.models.settings.ThemeMode
import com.russhwolf.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull

/** What a backup can carry. A snapshot holds only the parts it was made with. */
internal enum class BackupPart {
	/** The account: server address, user, password and the custom headers its calls carry. */
	SERVER,

	/** Third-party services: AudioMuse-AI, Lidarr, ListenBrainz, Koito, Last.fm, Deezer. */
	INTEGRATIONS,

	/** How the app behaves and looks, minus whatever belongs to this device alone. */
	SETTINGS,

	/** Which songs and collections are declared for download — the intent, never the audio. */
	DOWNLOADS,

	/** This device's play log. */
	HISTORY;

	companion object {
		/** What a new backup offers: the account, its integrations and the app's settings. */
		val defaults: Set<BackupPart> = setOf(SERVER, INTEGRATIONS, SETTINGS)
	}
}

/** How large a group may get before it is refused, so a hostile file can't exhaust memory. */
internal object BackupLimits {
	const val MAX_TEXT = 8192
	const val MAX_URL = 2048
	const val MAX_ID = 256
	const val MAX_SONGS = 20_000
	const val MAX_COLLECTIONS = 5_000
	const val MAX_PLAYS = 50_000

	/** 2100-01-01T00:00:00Z: anything later is a broken clock, not a play. */
	const val MAX_PLAYED_AT = 4_102_444_800L
}

/** Why a snapshot can't be used. Never carries a value from the backup. */
internal enum class BackupInvalidReason {
	/** A single value is malformed or out of bounds. */
	VALUE,

	/** A group is missing, oversized, or holds values of the wrong shape. */
	GROUP,

	/** The account fields don't form a usable, self-consistent sign-in. */
	ACCOUNT,
}

/** Thrown by [BackupSnapshot.validate]; the format layer maps it to a generic "invalid". */
internal class BackupInvalidException(
	val reason: BackupInvalidReason,
	/** A scope key or field name, never a value from the backup. */
	val field: String,
) : IllegalArgumentException("invalid backup $reason: $field")

/** Which account a snapshot's library data belongs to. Travels with downloads and history. */
@Serializable
internal data class BackupOrigin(val url: String, val username: String)

/** A sign-in: everything [eu.depau.loak.domain.manager.SessionManager] needs, and its headers. */
@Serializable
internal data class BackupServer(
	val url: String,
	val username: String,
	val password: String,
	val headers: String = "",
)

/** A collection declared for download: the server-owned id and what kind of thing it is. */
@Serializable
internal data class BackupCollection(val id: String, val type: DownloadCollectionType)

/** Which songs and collections were declared for download. The files themselves stay put. */
@Serializable
internal data class BackupDownloads(
	val songIds: List<String> = emptyList(),
	val collections: List<BackupCollection> = emptyList(),
)

/** One counted play, at epoch seconds. */
@Serializable
internal data class BackupPlay(val songId: String, val playedAt: Long)

/**
 * Everything one device hands to another. Secret DTOs: never log them, never auto-save them as
 * state, and never read them back into anything but the typed scope below.
 */
@Serializable
internal data class BackupSnapshot(
	val origin: BackupOrigin? = null,
	val server: BackupServer? = null,
	val integrations: JsonObject? = null,
	val appSettings: JsonObject? = null,
	val downloads: BackupDownloads? = null,
	val history: List<BackupPlay>? = null,
	val equaliser: EqualiserConfig? = null,
) {
	/** The parts this snapshot actually carries. */
	val parts: Set<BackupPart>
		get() = buildSet {
			if (server != null) add(BackupPart.SERVER)
			if (integrations != null) add(BackupPart.INTEGRATIONS)
			if (appSettings != null || equaliser != null) add(BackupPart.SETTINGS)
			if (downloads != null) add(BackupPart.DOWNLOADS)
			if (history != null) add(BackupPart.HISTORY)
		}

	/** Includes custom headers: an arbitrary header can carry a private key or token. */
	val hasSignIns: Boolean
		get() = server?.let { it.password.isNotBlank() || it.headers.isNotBlank() } == true ||
			integrations?.any { (key, value) ->
				key in SECRET_KEYS && value is JsonPrimitive && value.isString && value.content.isNotBlank()
			} == true

	/**
	 * Rejects malformed values, groups that can't belong together and an account that isn't a
	 * usable sign-in. Pure: reads nothing, writes nothing.
	 */
	fun validate() {
		origin?.let { checkAccount(it.url, it.username) }
		server?.let {
			checkAccount(it.url, it.username)
			if (it.password.isBlank() || it.password.length > BackupLimits.MAX_TEXT) {
				throw invalid(BackupInvalidReason.ACCOUNT, "server.password")
			}
			if (it.headers.length > BackupLimits.MAX_TEXT) {
				throw invalid(BackupInvalidReason.VALUE, "server.headers")
			}
			// one account, not two: an origin that disagrees with the sign-in is a spliced file
			if (origin != null && (origin.url != it.url || origin.username != it.username)) {
				throw invalid(BackupInvalidReason.ACCOUNT, "origin")
			}
		}
		// song ids only mean anything on the server they came from
		if ((downloads != null || history != null) && origin == null) {
			throw invalid(BackupInvalidReason.GROUP, "origin")
		}
		downloads?.let {
			if (it.songIds.size > BackupLimits.MAX_SONGS ||
				it.collections.size > BackupLimits.MAX_COLLECTIONS
			) {
				throw invalid(BackupInvalidReason.GROUP, "downloads")
			}
			it.songIds.forEach(::checkId)
			it.collections.forEach { collection -> checkId(collection.id) }
		}
		history?.let {
			if (it.size > BackupLimits.MAX_PLAYS) throw invalid(BackupInvalidReason.GROUP, "history")
			it.forEach { play ->
				checkId(play.songId)
				if (play.playedAt <= 0 || play.playedAt > BackupLimits.MAX_PLAYED_AT) {
					throw invalid(BackupInvalidReason.VALUE, "history.playedAt")
				}
			}
		}
		// both groups must fit the typed scope before anything is written
		integrations?.let { group -> INTEGRATION_SETTINGS.forEach { it.validate(group) } }
		appSettings?.let { group -> APP_SETTINGS.forEach { it.validate(group) } }
		equaliser?.let { config ->
			if (config.bandCount !in 0..128 || config.bandLevels.keys.any { it !in 0..127 } ||
				config.bandLevels.values.any { !it.isFinite() } ||
				config.bandFrequencies.size > 128 ||
				!config.bandLowerRange.isFinite() || !config.bandUpperRange.isFinite() ||
				config.bandLowerRange > config.bandUpperRange
			) throw invalid(BackupInvalidReason.VALUE, "equaliser")
		}
	}
}

private val SECRET_KEYS = setOf(
	"audioMusePassword",
	"audioMuseToken",
	"audioMuseCustomHeaders",
	"lidarrApiKey",
	"lidarrCustomHeaders",
	"koitoApiKey",
)

private fun invalid(reason: BackupInvalidReason, field: String): Nothing =
	throw BackupInvalidException(reason, field)

private fun checkAccount(url: String, username: String) {
	if (url.length > BackupLimits.MAX_URL) throw invalid(BackupInvalidReason.VALUE, "url")
	if (username.isBlank() || username.length > BackupLimits.MAX_ID ||
		username.any { it.isWhitespace() || it.isISOControl() }
	) {
		throw invalid(BackupInvalidReason.ACCOUNT, "username")
	}
	val trimmed = url.trim()
	val host = trimmed.substringAfter("://", missingDelimiterValue = "")
		.substringBefore('/')
	if (host.isBlank() || trimmed.any { it.isWhitespace() || it.isISOControl() }) {
		throw invalid(BackupInvalidReason.ACCOUNT, "url")
	}
	// the app stores what normalizeInstanceUrl produces, so a scheme is always there
	if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) {
		throw invalid(BackupInvalidReason.ACCOUNT, "url")
	}
}

private fun checkId(id: String) {
	if (id.isBlank() || id.length > BackupLimits.MAX_ID || id.any { it.isISOControl() }) {
		throw invalid(BackupInvalidReason.VALUE, "id")
	}
}

/**
 * One preference in the portable scope: the key it travels under, how it is read and written,
 * and how a value of the wrong shape is refused. A group carries only the values that differ
 * from the default, so a key it doesn't hold restores as the default.
 */
internal sealed interface BackupSetting {
	val key: String
	fun encode(prefs: PreferenceManager): JsonPrimitive

	/** Throws [BackupInvalidException] when [group] holds a value of the wrong shape. */
	fun validate(group: JsonObject)

	fun apply(prefs: PreferenceManager, group: JsonObject)
}

private class TypedSetting<T>(
	override val key: String,
	private val reader: (PreferenceManager) -> T,
	private val writer: (PreferenceManager, T) -> Unit,
	private val encoder: (T) -> JsonPrimitive,
	private val decoder: (JsonPrimitive) -> T,
) : BackupSetting {
	private fun value(group: JsonObject): T? =
		group[key]?.let { decoder(it as? JsonPrimitive ?: throw invalid(BackupInvalidReason.GROUP, key)) }

	override fun encode(prefs: PreferenceManager) = encoder(reader(prefs))

	override fun validate(group: JsonObject) {
		value(group)
	}

	override fun apply(prefs: PreferenceManager, group: JsonObject) {
		writer(prefs, value(group) ?: reader(DEFAULTS))
	}
}

/** The app's defaults, read from a store that holds nothing and keeps nothing. */
private val DEFAULTS by lazy { PreferenceManager(EmptySettings) }

private object EmptySettings : Settings {
	override val keys = emptySet<String>()
	override val size = 0
	override fun clear() {}
	override fun remove(key: String) {}
	override fun hasKey(key: String) = false
	override fun putInt(key: String, value: Int) {}
	override fun getInt(key: String, defaultValue: Int) = defaultValue
	override fun getIntOrNull(key: String): Int? = null
	override fun putLong(key: String, value: Long) {}
	override fun getLong(key: String, defaultValue: Long) = defaultValue
	override fun getLongOrNull(key: String): Long? = null
	override fun putString(key: String, value: String) {}
	override fun getString(key: String, defaultValue: String) = defaultValue
	override fun getStringOrNull(key: String): String? = null
	override fun putFloat(key: String, value: Float) {}
	override fun getFloat(key: String, defaultValue: Float) = defaultValue
	override fun getFloatOrNull(key: String): Float? = null
	override fun putDouble(key: String, value: Double) {}
	override fun getDouble(key: String, defaultValue: Double) = defaultValue
	override fun getDoubleOrNull(key: String): Double? = null
	override fun putBoolean(key: String, value: Boolean) {}
	override fun getBoolean(key: String, defaultValue: Boolean) = defaultValue
	override fun getBooleanOrNull(key: String): Boolean? = null
}

private fun boolSetting(
	key: String,
	read: (PreferenceManager) -> Boolean,
	write: (PreferenceManager, Boolean) -> Unit,
) = TypedSetting(key, read, write, { JsonPrimitive(it) }, { it.booleanOrNull ?: throw invalid(BackupInvalidReason.VALUE, key) })

private fun intSetting(
	key: String,
	read: (PreferenceManager) -> Int,
	write: (PreferenceManager, Int) -> Unit,
) = TypedSetting(key, read, write, { JsonPrimitive(it) }, { it.intOrNull ?: throw invalid(BackupInvalidReason.VALUE, key) })

private fun floatSetting(
	key: String,
	read: (PreferenceManager) -> Float,
	write: (PreferenceManager, Float) -> Unit,
) = TypedSetting(key, read, write, { JsonPrimitive(it) }, {
	it.floatOrNull?.takeIf(Float::isFinite) ?: throw invalid(BackupInvalidReason.VALUE, key)
})

private fun textSetting(
	key: String,
	read: (PreferenceManager) -> String,
	write: (PreferenceManager, String) -> Unit,
	accepts: (String) -> Boolean = { true },
) = TypedSetting(key, read, write, { JsonPrimitive(it) }, {
	if (!it.isString || it.content.length > BackupLimits.MAX_TEXT || !accepts(it.content)) {
		throw invalid(BackupInvalidReason.VALUE, key)
	}
	it.content
})

private inline fun <reified T> validConfig(value: String, valid: (T) -> Boolean): Boolean =
	value.isEmpty() || runCatching { Json.decodeFromString<T>(value) }.getOrNull()?.let(valid) == true

private fun <E : Enum<E>> enumSetting(
	key: String,
	entries: List<E>,
	read: (PreferenceManager) -> E,
	write: (PreferenceManager, E) -> Unit,
) = TypedSetting(
	key,
	read,
	write,
	{ JsonPrimitive(it.name) },
	{ primitive ->
		entries.firstOrNull { it.name == primitive.content }
			?: throw invalid(BackupInvalidReason.VALUE, key)
	},
)

/**
 * The integrations that travel. Each is written through [PreferenceManager], so a restored
 * address, key or header is taught to the crash-report censor as it lands.
 */
internal val INTEGRATION_SETTINGS: List<BackupSetting> = listOf(
	boolSetting("audioMuseIntegration", { it.audioMuseIntegration }, { p, v -> p.audioMuseIntegration = v }),
	boolSetting("audioMuseHome", { it.audioMuseHome }, { p, v -> p.audioMuseHome = v }),
	boolSetting("audioMuseDescribe", { it.audioMuseDescribe }, { p, v -> p.audioMuseDescribe = v }),
	boolSetting("audioMuseAskAi", { it.audioMuseAskAi }, { p, v -> p.audioMuseAskAi = v }),
	textSetting("audioMuseUrl", { it.audioMuseUrl }, { p, v -> p.audioMuseUrl = v }),
	textSetting("audioMuseUsername", { it.audioMuseUsername }, { p, v -> p.audioMuseUsername = v }),
	textSetting("audioMusePassword", { it.audioMusePassword }, { p, v -> p.audioMusePassword = v }),
	textSetting("audioMuseToken", { it.audioMuseToken }, { p, v -> p.audioMuseToken = v }),
	textSetting("audioMuseCustomHeaders", { it.audioMuseCustomHeaders }, { p, v -> p.audioMuseCustomHeaders = v }),
	boolSetting("audioMuseInheritServerHeaders", { it.audioMuseInheritServerHeaders }, { p, v -> p.audioMuseInheritServerHeaders = v }),
	textSetting("lidarrUrl", { it.lidarrUrl }, { p, v -> p.lidarrUrl = v }),
	textSetting("lidarrApiKey", { it.lidarrApiKey }, { p, v -> p.lidarrApiKey = v }),
	textSetting("lidarrCustomHeaders", { it.lidarrCustomHeaders }, { p, v -> p.lidarrCustomHeaders = v }),
	boolSetting("lidarrInheritServerHeaders", { it.lidarrInheritServerHeaders }, { p, v -> p.lidarrInheritServerHeaders = v }),
	textSetting("lidarrLastRootFolder", { it.lidarrLastRootFolder }, { p, v -> p.lidarrLastRootFolder = v }),
	intSetting("lidarrLastQualityProfileId", { it.lidarrLastQualityProfileId }, { p, v -> p.lidarrLastQualityProfileId = v }),
	boolSetting("discoverTabEnabled", { it.discoverTabEnabled }, { p, v -> p.discoverTabEnabled = v }),
	boolSetting("deezerEnabled", { it.deezerEnabled }, { p, v -> p.deezerEnabled = v }),
	boolSetting("smartPlaylistsEnabled", { it.smartPlaylistsEnabled }, { p, v -> p.smartPlaylistsEnabled = v }),
	textSetting("listenBrainzUsername", { it.listenBrainzUsername }, { p, v -> p.listenBrainzUsername = v }),
	textSetting("listeningHistorySource", { it.listeningHistorySource }, { p, v -> p.listeningHistorySource = v }),
	textSetting("koitoUrl", { it.koitoUrl }, { p, v -> p.koitoUrl = v }),
	textSetting("koitoApiKey", { it.koitoApiKey }, { p, v -> p.koitoApiKey = v }),
	textSetting("lastFmUsername", { it.lastFmUsername }, { p, v -> p.lastFmUsername = v }),
)

/**
 * The app settings that travel. Deliberately absent, because they belong to this device or to
 * where it is right now: the device name, the server's custom headers (they travel with
 * [BackupPart.SERVER]), offline/roaming/cellular download switches, the audio cache, the
 * in-app volume, crash reporting and update checks, sync and notification timestamps, the
 * onboarding and feature-seen markers, the last playlist, the Discover search history and the
 * queue pane's open state.
 */
internal val APP_SETTINGS: List<BackupSetting> = listOf(
	enumSetting("queueInfoType", QueueInfoType.entries, { it.queueInfoType }, { p, v -> p.queueInfoType = v }),
	enumSetting("nowPlayingBackgroundStyle", NowPlayingBackgroundStyle.entries, { it.nowPlayingBackgroundStyle }, { p, v -> p.nowPlayingBackgroundStyle = v }),
	boolSetting("swipeToSkip", { it.swipeToSkip }, { p, v -> p.swipeToSkip = v }),
	enumSetting("coverArtQuality", CoverArtQuality.entries, { it.coverArtQuality }, { p, v -> p.coverArtQuality = v }),
	boolSetting("enableRatings", { it.enableRatings }, { p, v -> p.enableRatings = v }),
	boolSetting("lyricsAutoscroll", { it.lyricsAutoscroll }, { p, v -> p.lyricsAutoscroll = v }),
	boolSetting("lyricsKeepAlive", { it.lyricsKeepAlive }, { p, v -> p.lyricsKeepAlive = v }),
	boolSetting("lyricsBlur", { it.lyricsBlur }, { p, v -> p.lyricsBlur = v }),
	boolSetting("lyricsBrightInactive", { it.lyricsBrightInactive }, { p, v -> p.lyricsBrightInactive = v }),
	boolSetting("enableScrobbling", { it.enableScrobbling }, { p, v -> p.enableScrobbling = v }),
	floatSetting("scrobblePercentage", { it.scrobblePercentage }, { p, v -> p.scrobblePercentage = v }),
	enumSetting("replayGainMode", ReplayGainMode.entries, { it.replayGainMode }, { p, v -> p.replayGainMode = v }),
	floatSetting("rgAmpGain", { it.rgAmpGain }, { p, v -> p.rgAmpGain = v }),
	floatSetting("ampGain", { it.ampGain }, { p, v -> p.ampGain = v }),
	boolSetting("gaplessPlayback", { it.gaplessPlayback }, { p, v -> p.gaplessPlayback = v }),
	boolSetting("audioOffload", { it.audioOffload }, { p, v -> p.audioOffload = v }),
	enumSetting("streamingQualityWifi", StreamingQuality.entries, { it.streamingQualityWifi }, { p, v -> p.streamingQualityWifi = v }),
	enumSetting("streamingQualityCellular", StreamingQuality.entries, { it.streamingQualityCellular }, { p, v -> p.streamingQualityCellular = v }),
	boolSetting("isAdvancedTranscodingActive", { it.isAdvancedTranscodingActive }, { p, v -> p.isAdvancedTranscodingActive = v }),
	intSetting("customMaxBitrateWifi", { it.customMaxBitrateWifi }, { p, v -> p.customMaxBitrateWifi = v }),
	intSetting("customMaxBitrateCellular", { it.customMaxBitrateCellular }, { p, v -> p.customMaxBitrateCellular = v }),
	textSetting("customFormatWifi", { it.customFormatWifi }, { p, v -> p.customFormatWifi = v }),
	textSetting("customFormatCellular", { it.customFormatCellular }, { p, v -> p.customFormatCellular = v }),
	enumSetting("downloadQuality", StreamingQuality.entries, { it.downloadQuality }, { p, v -> p.downloadQuality = v }),
	boolSetting("isAdvancedDownloadTranscodingActive", { it.isAdvancedDownloadTranscodingActive }, { p, v -> p.isAdvancedDownloadTranscodingActive = v }),
	intSetting("customDownloadMaxBitrate", { it.customDownloadMaxBitrate }, { p, v -> p.customDownloadMaxBitrate = v }),
	textSetting("customDownloadFormat", { it.customDownloadFormat }, { p, v -> p.customDownloadFormat = v }),
	boolSetting("nowPlayingSongInfo", { it.nowPlayingSongInfo }, { p, v -> p.nowPlayingSongInfo = v }),
	enumSetting("nowPlayingSliderStyle", NowPlayingSliderStyle.entries, { it.nowPlayingSliderStyle }, { p, v -> p.nowPlayingSliderStyle = v }),
	enumSetting("nowPlayingCoverArtAction", CoverArtTapAction.entries, { it.nowPlayingCoverArtAction }, { p, v -> p.nowPlayingCoverArtAction = v }),
	enumSetting("explicitContentPlayback", ExplicitContentPlayback.entries, { it.explicitContentPlayback }, { p, v -> p.explicitContentPlayback = v }),
	boolSetting("autoFillQueue", { it.autoFillQueue }, { p, v -> p.autoFillQueue = v }),
	boolSetting("queueSyncEnabled", { it.queueSyncEnabled }, { p, v -> p.queueSyncEnabled = v }),
	enumSetting("startupQueue", StartupQueue.entries, { it.startupQueue }, { p, v -> p.startupQueue = v }),
	textSetting("startupPlaylistId", { it.startupPlaylistId }, { p, v -> p.startupPlaylistId = v }),
	enumSetting("quickPicksDecay", QuickPicksDecay.entries, { it.quickPicksDecay }, { p, v -> p.quickPicksDecay = v }),
	enumSetting("bottomBarCollapseMode", BottomBarCollapseMode.entries, { it.bottomBarCollapseMode }, { p, v -> p.bottomBarCollapseMode = v }),
	enumSetting("miniPlayerStyle", MiniPlayerStyle.entries, { it.miniPlayerStyle }, { p, v -> p.miniPlayerStyle = v }),
	enumSetting("theme", Theme.entries, { it.theme }, { p, v -> p.theme = v }),
	enumSetting("themeMode", ThemeMode.entries, { it.themeMode }, { p, v -> p.themeMode = v }),
	textSetting(
		"paletteStyle", { it.customPaletteStyle?.name.orEmpty() },
		{ p, v -> p.customPaletteStyle = PaletteStyle.entries.firstOrNull { it.name == v } },
	) { value -> value.isEmpty() || PaletteStyle.entries.any { it.name == value } },
	textSetting("navbarConfig", { it.navbarConfigText }, { p, v -> p.navbarConfigText = v }) {
		validConfig<NavbarConfig>(it) { config ->
			config.tabs.size <= NavbarTab.Id.entries.size && config.tabs.distinctBy { tab -> tab.id } == config.tabs
		}
	},
	textSetting("lyricsConfig", { it.lyricsConfigText }, { p, v -> p.lyricsConfigText = v }) {
		validConfig<LyricsConfig>(it) { config ->
			config.lyricsPlusMirrors.size <= 32 &&
				config.providers.distinctBy { provider -> provider.id } == config.providers
		}
	},
	boolSetting("dynamicTheming", { it.dynamicTheming }, { p, v -> p.dynamicTheming = v }),
	floatSetting("paletteAccentH", { it.paletteAccentH }, { p, v -> p.paletteAccentH = v }),
	enumSetting("albumListViewMode", ListViewMode.entries, { it.albumListViewMode }, { p, v -> p.albumListViewMode = v }),
	enumSetting("playlistListViewMode", ListViewMode.entries, { it.playlistListViewMode }, { p, v -> p.playlistListViewMode = v }),
	enumSetting("artistListViewMode", ListViewMode.entries, { it.artistListViewMode }, { p, v -> p.artistListViewMode = v }),
	textSetting("albumSorting", { it.albumSorting }, { p, v -> p.albumSorting = v }),
	boolSetting("albumSortReversed", { it.albumSortReversed }, { p, v -> p.albumSortReversed = v }),
	textSetting("songSorting", { it.songSorting }, { p, v -> p.songSorting = v }),
	boolSetting("songSortReversed", { it.songSortReversed }, { p, v -> p.songSortReversed = v }),
	enumSetting("artistSorting", DomainArtistListType.entries, { it.artistSorting }, { p, v -> p.artistSorting = v }),
	enumSetting("playlistSorting", DomainPlaylistListType.entries, { it.playlistSorting }, { p, v -> p.playlistSorting = v }),
	boolSetting("playlistSortReversed", { it.playlistSortReversed }, { p, v -> p.playlistSortReversed = v }),
	intSetting("albumFilters", { it.albumFilters }, { p, v -> p.albumFilters = v }),
	intSetting("songFilters", { it.songFilters }, { p, v -> p.songFilters = v }),
	intSetting("artistFilters", { it.artistFilters }, { p, v -> p.artistFilters = v }),
	intSetting("playlistFilters", { it.playlistFilters }, { p, v -> p.playlistFilters = v }),
	boolSetting("newAlbumsNotifications", { it.newAlbumsNotifications }, { p, v -> p.newAlbumsNotifications = v }),
	boolSetting("shakeToSendFeedback", { it.shakeToSendFeedback }, { p, v -> p.shakeToSendFeedback = v }),
)

/**
 * The group as it travels: one entry per key of [settings] whose value on this device differs
 * from the default. Defaults are most of them, and leaving them out is what fits a QR code.
 */
internal fun PreferenceManager.exportBackup(settings: List<BackupSetting>): JsonObject =
	JsonObject(
		settings.mapNotNull { setting ->
			setting.encode(this).takeIf { it != setting.encode(DEFAULTS) }?.let { setting.key to it }
		}.toMap()
	)

/** Writes every key [settings] lists: the group's value, or the default where it has none. */
internal fun JsonObject.applyBackup(settings: List<BackupSetting>, prefs: PreferenceManager) {
	settings.forEach { it.apply(prefs, this) }
}

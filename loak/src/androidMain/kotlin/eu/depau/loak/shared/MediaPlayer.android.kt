package eu.depau.loak.shared

import eu.depau.loak.di.COVER_ART_MEDIUM
import android.app.Application
import android.app.PendingIntent
import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Bundle
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import eu.depau.loak.domain.models.formatSampleRate
import eu.depau.loak.util.effectiveGain
import kotlin.math.roundToInt
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.ktor.KtorDataSource
import androidx.media3.exoplayer.BaseRenderer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.ogg.OggExtractor
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.ts.AdtsExtractor
import androidx.media3.extractor.wav.WavExtractor
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionError
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import coil3.ImageLoader
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.SettableFuture
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.R
import eu.depau.loak.generated.resources.action_shuffle
import eu.depau.loak.generated.resources.action_view_album
import eu.depau.loak.generated.resources.notice_added_to_queue
import eu.depau.loak.generated.resources.notice_play_next
import org.jetbrains.compose.resources.StringResource
import eu.depau.loak.generated.resources.action_log_in
import eu.depau.loak.generated.resources.info_log_in_to_browse
import eu.depau.loak.generated.resources.action_instant_mix
import eu.depau.loak.generated.resources.action_repeat
import eu.depau.loak.generated.resources.info_sign_in_on_phone
import eu.depau.loak.generated.resources.action_add_to_queue
import eu.depau.loak.generated.resources.action_play_next
import org.jetbrains.compose.resources.getString
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject
import eu.depau.loak.data.database.dao.AlbumDao
import eu.depau.loak.data.database.entities.TransferCategory
import eu.depau.loak.data.database.mappers.toDomainModel
import eu.depau.loak.di.ResourceProvider
import eu.depau.loak.domain.manager.AndroidScrobbleManager
import eu.depau.loak.domain.manager.AudioFetcher
import eu.depau.loak.domain.manager.AudioGainManager
import eu.depau.loak.domain.manager.AudioStore
import eu.depau.loak.domain.manager.ConnectivityManager
import eu.depau.loak.domain.manager.DownloadManager
import eu.depau.loak.domain.manager.EqualiserManager
import eu.depau.loak.domain.manager.NetworkStatsManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.QueueSyncManager
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.domain.manager.SyncManager
import eu.depau.loak.domain.manager.prefetchTargets
import eu.depau.loak.domain.models.AudioQuality
import eu.depau.loak.domain.models.DomainExplicitStatus
import eu.depau.loak.domain.models.DomainRadio
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.domain.models.DomainSongCollection
import eu.depau.loak.domain.models.PlaybackDetails
import eu.depau.loak.domain.models.formatCodecName
import eu.depau.loak.domain.models.settings.EqualiserMode
import eu.depau.loak.domain.models.settings.ReplayGainMode
import eu.depau.loak.domain.repositories.PlayerStateRepository
import eu.depau.loak.domain.repositories.SongRepository
import eu.depau.loak.exoplayer.AudioGainProcessor
import eu.depau.loak.exoplayer.ExoPlayerCoilBitmapLoader
import eu.depau.loak.exoplayer.StoreDataSource
import eu.depau.loak.exoplayer.fetchSong
import eu.depau.loak.exoplayer.songId
import eu.depau.loak.exoplayer.songUri
import eu.depau.loak.ui.core.PlayerUiState
import eu.depau.loak.util.Logger
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds


internal data class AndroidAudioSinkState(
	val songId: String? = null,
	val decoder: String? = null,
	val pcmFormat: String? = null,
	val outputFormat: String? = null,
	val isOffloaded: Boolean = false
)

internal object AndroidAudioSinkTracker {
	val state = MutableStateFlow(AndroidAudioSinkState())
}

internal fun currentAudioOutputDevice(context: Context): String? {
	val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
	val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
	val preferred = devices.firstOrNull {
		it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
			it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
			(android.os.Build.VERSION.SDK_INT >= 31 && (it.type == 26 || it.type == 27))
	} ?: devices.firstOrNull {
		it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
			it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
			it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
			it.type == AudioDeviceInfo.TYPE_USB_DEVICE
	} ?: devices.firstOrNull {
		it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
	} ?: devices.firstOrNull()

	return preferred?.productName?.toString()?.ifBlank { null }
		?: when {
			preferred == null -> null
			preferred.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
				preferred.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
				(android.os.Build.VERSION.SDK_INT >= 31 && (preferred.type == 26 || preferred.type == 27)) -> "Bluetooth audio"
			preferred.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || preferred.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphones"
			preferred.type == AudioDeviceInfo.TYPE_USB_HEADSET || preferred.type == AudioDeviceInfo.TYPE_USB_DEVICE -> "USB audio"
			preferred.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
			else -> null
		}
}
@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalCoroutinesApi::class)
class PlaybackService : MediaLibraryService(), KoinComponent {
	private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

	private var mediaSession: MediaLibrarySession? = null
	private val library = PlaybackLibrary()

	/** The last browse search, which the car then asks for page by page. */
	private var searchResults: Pair<String, List<MediaItem>> = "" to emptyList()
	private val audioGainProcessor: AudioGainProcessor by inject()
	private val serviceScope = MainScope()
	private var scrobbleManager: AndroidScrobbleManager? = null
	private val resourceProvider: ResourceProvider by inject()

	private val connectivityManager: ConnectivityManager by inject()

	private val syncManager: SyncManager by inject()
	private val sessionManager: SessionManager by inject()
	private val preferenceManager: PreferenceManager by inject()
	private val equaliserManager: EqualiserManager by inject()
	private val imageLoader: ImageLoader by inject()
	private val songRepository: SongRepository by inject()
	private val stateRepository: PlayerStateRepository by inject()
	private val networkStatsManager: NetworkStatsManager by inject()
	private val audioStore: AudioStore by inject()
	private val audioFetcher: AudioFetcher by inject()
	private val currentSongId = MutableStateFlow<String?>(null)
	/** The player's shuffle and repeat modes, which the shuffle and repeat buttons show. */
	private val modes = MutableStateFlow(false to Player.REPEAT_MODE_OFF)
	private val networkReads = MutableStateFlow(0)
	private var prefetchJob: Job? = null

	/** Current and prefetched songs, protected from eviction. */
	private var retained = emptySet<String>()

	private var equaliser: Equalizer? = null
	private var audioEffectSessionId: Int = C.AUDIO_SESSION_ID_UNSET
	private var currentAudioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
	private var equaliserMode: EqualiserMode = EqualiserMode.Disabled

	override fun onCreate() {
		super.onCreate()
		// songs mostly play from disk (see StoreDataSource); what still streams (radio, songs
		// with the cache off) refills in rare long bursts rather than a trickle
		val loadControl = DefaultLoadControl.Builder()
			.setBufferDurationsMs(
				/* minBufferMs = */ 120_000,
				/* maxBufferMs = */ 600_000,
				/* bufferForPlaybackMs = */ 2_500,
				/* bufferForPlaybackAfterRebufferMs = */ 5_000
			)
			.setTargetBufferBytes(64 * 1024 * 1024)
			.setPrioritizeTimeOverSizeThresholds(false)
			.setBackBuffer(10_000, true)
			.build()

		val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
			.build().apply {
				setSmallIcon(resourceProvider.icLoak)
			}

		val httpDataSourceFactory = KtorDataSource.Factory(sessionManager.api.httpClient)
		val upstreamFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)
			.setTransferListener(StreamStatsListener(networkStatsManager))
		val dataSourceFactory = DataSource.Factory {
			StoreDataSource(
				upstreamFactory.createDataSource(),
				audioStore,
				audioFetcher,
				networkStatsManager,
				connectivityManager,
				::streamSource,
				networkReads
			)
		}

		val extractorsFactory = ExtractorsFactory {
			arrayOf(
				FlacExtractor(),
				WavExtractor(),
				FragmentedMp4Extractor(DefaultSubtitleParserFactory.UNSUPPORTED),
				Mp4Extractor(DefaultSubtitleParserFactory.UNSUPPORTED),
				OggExtractor(),
				MatroskaExtractor(DefaultSubtitleParserFactory.UNSUPPORTED),
				AdtsExtractor(AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING),
				Mp3Extractor(Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING)
			)
		}

		val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

		val audioRenderer = RenderersFactory { handler, _, audioListener, _, _ ->
			arrayOf<BaseRenderer>(
				MediaCodecAudioRenderer(
					applicationContext,
					MediaCodecSelector.DEFAULT,
					handler,
					audioListener,
					DefaultAudioSink.Builder(applicationContext)
						.setAudioProcessors(arrayOf(audioGainProcessor))
						.build()
				)
			)
		}

		val player = ExoPlayer.Builder(this, audioRenderer)
			.setLoadControl(loadControl)
			.setMediaSourceFactory(mediaSourceFactory)
			.setHandleAudioBecomingNoisy(true)
			.setWakeMode(C.WAKE_MODE_NETWORK)
			.build()
			.apply {
				setAudioAttributes(
					AudioAttributes.Builder()
						.setUsage(C.USAGE_MEDIA)
						.setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
						.build(),
					true
				)
				setMediaNotificationProvider(notificationProvider)
				trackSelectionParameters =
					trackSelectionParameters.buildUpon().setAudioOffloadPreferences(
						TrackSelectionParameters.AudioOffloadPreferences
							.Builder()
							.setIsGaplessSupportRequired(preferenceManager.gaplessPlayback)
							.setAudioOffloadMode(
								if (preferenceManager.audioOffload) {
									TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
								} else {
									TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
								}
							)
							.build()
					).build()
			}

		scrobbleManager =
			AndroidScrobbleManager(
				player,
				serviceScope,
				connectivityManager,
				syncManager,
				sessionManager,
				preferenceManager
			)

		val sessionIntent = applicationContext.packageManager
			.getLaunchIntentForPackage(applicationContext.packageName)
			?.apply {
				flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or
					Intent.FLAG_ACTIVITY_CLEAR_TOP
			}

		val sessionPendingIntent = PendingIntent.getActivity(
			this,
			0,
			sessionIntent,
			PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
		)

		val bitmapLoader = ExoPlayerCoilBitmapLoader(applicationContext, imageLoader)

		// skipping is a request to hear the other song: the notification, headsets, the car and
		// the app's own buttons all skip through here, and none should stay paused
		val sessionPlayer = object : ForwardingPlayer(player) {
			override fun seekToNext() = super.seekToNext().also { play() }
			override fun seekToNextMediaItem() = super.seekToNextMediaItem().also { play() }
			override fun seekToPrevious() = super.seekToPrevious().also { play() }
			override fun seekToPreviousMediaItem() =
				super.seekToPreviousMediaItem().also { play() }
		}

		mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, SessionCallback())
			.setSessionActivity(sessionPendingIntent)
			.setBitmapLoader(bitmapLoader)
			.setCommandButtonsForMediaItems(menuButtons())
			.build()

		// skipping, ReplayGain, Autoplay and saving the queue live in the player view model: the
		// car or a headset can start playback without the app's screen ever creating it
		get<MediaPlayerViewModel>()

		currentAudioSessionId = player.audioSessionId
		equaliserMode = equaliserManager.config.value.mode
		applyEqualiserMode(equaliserMode, currentAudioSessionId)

		player.addListener(object : Player.Listener {
			override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
				currentSongId.value = mediaItem?.mediaId
				AndroidAudioSinkTracker.state.value = AndroidAudioSinkState(songId = mediaItem?.mediaId)
				schedulePrefetch(player)
			}

			override fun onTimelineChanged(timeline: Timeline, reason: Int) =
				schedulePrefetch(player)

			override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
				schedulePrefetch(player)

			override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
				modes.value = shuffleModeEnabled to player.repeatMode
				schedulePrefetch(player)
			}

			override fun onRepeatModeChanged(repeatMode: Int) {
				modes.value = player.shuffleModeEnabled to repeatMode
				schedulePrefetch(player)
			}

			override fun onAudioSessionIdChanged(audioSessionId: Int) {
				currentAudioSessionId = audioSessionId
				applyEqualiserMode(equaliserMode, audioSessionId)
			}
		})

		player.addAnalyticsListener(object : AnalyticsListener {
			override fun onAudioDecoderInitialized(
				eventTime: AnalyticsListener.EventTime,
				decoderName: String,
				initializedTimestampMs: Long,
				initializationDurationMs: Long
			) {
				AndroidAudioSinkTracker.state.update {
					it.copy(songId = currentSongId.value, decoder = decoderName)
				}
			}

			override fun onAudioTrackInitialized(
				eventTime: AnalyticsListener.EventTime,
				audioTrackConfig: AudioSink.AudioTrackConfig
			) {
				val pcm = when (audioTrackConfig.encoding) {
					AudioFormat.ENCODING_PCM_FLOAT -> "32-bit float PCM"
					else -> "16-bit PCM"
				}
				val channels = if (audioTrackConfig.channelConfig == AudioFormat.CHANNEL_OUT_MONO) "Mono" else "Stereo"
				val outFmt = "${formatSampleRate(audioTrackConfig.sampleRate)} · $channels"
				AndroidAudioSinkTracker.state.update {
					it.copy(
						songId = currentSongId.value,
						pcmFormat = pcm,
						outputFormat = outFmt,
						isOffloaded = audioTrackConfig.offload
					)
				}
			}
		})

		// a Wi-Fi lock only while the network is used; files need just the CPU
		serviceScope.launch {
			combine(audioFetcher.busy, networkReads) { fetching, reads -> fetching || reads > 0 }
				.distinctUntilChanged()
				.collect { player.setWakeMode(if (it) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL) }
		}

		// the extra buttons, in the notification and the car's now playing: star the current
		// song, shuffle, repeat, and an instant mix from it (radios get none)
		currentSongId.value = player.currentMediaItem?.mediaId
		modes.value = player.shuffleModeEnabled to player.repeatMode
		serviceScope.launch {
			val starred = currentSongId
				.flatMapLatest { id ->
					if (id == null || id.startsWith("radio_")) {
						flowOf(null)
					} else {
						songRepository.observeSongStarred(id)
					}
				}
			// Room re-emits on every write to the songs table (syncs, album views): each new
			// layout re-posts the notification, so only send real changes
			combine(starred, modes) { starred, modes -> starred to modes }
				.distinctUntilChanged()
				.collect { (starred, modes) ->
					mediaSession?.setCustomLayout(starred?.let { nowPlayingButtons(it, modes) }.orEmpty())
				}
		}

		// the car asked for the library while signed out and got an error: signing in, or out,
		// changes every list, so it asks again; the Downloads tab comes and goes with downloads
		serviceScope.launch {
			combine(sessionManager.isLoggedIn, library.hasDownloads) { _, _ -> }.drop(1).collect {
				mediaSession?.notifyChildrenChanged(PlaybackLibrary.ROOT, Int.MAX_VALUE, null)
			}
		}
		// Home leads with the downloads while offline
		serviceScope.launch {
			connectivityManager.isOnline.drop(1).collect {
				mediaSession?.notifyChildrenChanged(PlaybackLibrary.HOME, Int.MAX_VALUE, null)
			}
		}

		scope.launch(Dispatchers.Main) {
			equaliserManager.config.collect { config ->
				if (config.mode != equaliserMode) {
					equaliserMode = config.mode
					applyEqualiserMode(equaliserMode, currentAudioSessionId)
				} else {
					updateEqualiser()
				}
			}
		}
	}

	override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
		return mediaSession
	}

	override fun onTaskRemoved(rootIntent: Intent?) {
		pauseAllPlayersAndStopSelf()
	}

	override fun onDestroy() {
		// the process may go with the service, before the debounced save (car playback, no UI)
		get<MediaPlayerViewModel>().flushState()
		closeAudioEffectSession(audioEffectSessionId)
		releaseEqualiser()
		scrobbleManager?.release()
		serviceScope.cancel()
		stopForeground(STOP_FOREGROUND_REMOVE)
		mediaSession?.run {
			player.stop()
			player.release()
			release()
		}
		audioFetcher.cancelExcept(emptySet())
		retained.forEach(audioStore::release)
		retained = emptySet()
		super.onDestroy()
		mediaSession = null
		stopSelf()
	}

	private fun streamSource(songId: String) =
		streamSource(songId, sessionManager, connectivityManager, preferenceManager)

	/** How many songs to fetch ahead now, from the per-network-class read-ahead setting. */
	private fun prefetchCount(): Int = when {
		connectivityManager.isRoaming.value -> preferenceManager.prefetchReadAheadRoaming
		connectivityManager.isCellular.value -> preferenceManager.prefetchReadAheadMobile
		else -> preferenceManager.prefetchReadAheadWifi
	}

	/**
	 * Fetches the songs after the current one into the store, one at a time once nothing else is
	 * fetching (the current song first), so the next track plays from disk without waking the
	 * radio again. Redone on every queue or track change, which also stops stale fetches.
	 */
	private fun schedulePrefetch(player: Player) {
		// a bigger wifi read-ahead needs more than three candidates
		val maxAhead = maxOf(
			preferenceManager.prefetchReadAheadWifi,
			preferenceManager.prefetchReadAheadMobile,
			preferenceManager.prefetchReadAheadRoaming
		)
		val upcoming = player.upcoming().take(maxAhead)
			.map { player.getMediaItemAt(it).localConfiguration?.uri }
			.toList()
		val current = player.currentMediaItem?.localConfiguration?.uri?.songId
		val targets = prefetchTargets(
			current,
			upcoming.map { it?.songId },
			prefetchCount()
		)
		val keep = setOfNotNull(current) + targets
		(keep - retained).forEach(audioStore::retain)
		(retained - keep).forEach(audioStore::release)
		retained = keep
		audioFetcher.cancelExcept(keep)

		prefetchJob?.cancel()
		if (!player.playWhenReady) return
		prefetchJob = serviceScope.launch {
			audioFetcher.busy.first { !it }
			for (uri in upcoming.filterNotNull().filter { it.songId in targets }) {
				if (!connectivityManager.isOnline.value) break
				val id = uri.songId!!
				val wanted = streamSource(id).second
				if (audioStore.playable(id, wanted, online = true) != null) continue
				audioFetcher.fetchSong(uri, ::streamSource)
					?.progress?.first { it.done || it.failed }
			}
		}
	}

	/**
	 * The car's per-item menu, see [PlaybackLibrary.commandsFor]. Hosts read only the icon URI,
	 * and crash without one.
	 */
	private fun menuButtons() = runBlocking {
		suspend fun button(icon: Int, drawable: Int, action: String, name: StringResource) =
			CommandButton.Builder(icon)
				.setIconUri(library.iconUri(drawable))
				.setSessionCommand(SessionCommand(action, Bundle.EMPTY))
				.setDisplayName(getString(name))
				.build()
		listOf(
			button(
				CommandButton.ICON_SHUFFLE_ON, R.drawable.auto_shuffle,
				PlaybackLibrary.SHUFFLE_ITEM, Res.string.action_shuffle
			),
			button(
				CommandButton.ICON_QUEUE_NEXT, R.drawable.auto_play_next,
				PlaybackLibrary.PLAY_NEXT, Res.string.action_play_next
			),
			button(
				CommandButton.ICON_QUEUE_ADD, R.drawable.auto_add_to_queue,
				PlaybackLibrary.ADD_TO_QUEUE, Res.string.action_add_to_queue
			),
			button(
				CommandButton.ICON_ALBUM, R.drawable.auto_album,
				PlaybackLibrary.GO_TO_ALBUM, Res.string.action_view_album
			)
		)
	}

	/** Star, shuffle, repeat and instant mix, for a song [starred] or not. */
	private suspend fun nowPlayingButtons(
		starred: Boolean,
		modes: Pair<Boolean, Int>
	): List<CommandButton> {
		val (shuffle, repeat) = modes
		fun button(icon: Int, command: String, name: String) = CommandButton.Builder(icon)
			.setDisplayName(name)
			.setSessionCommand(SessionCommand(command, Bundle.EMPTY))
			.build()
		return listOf(
			makeStarButton(starred),
			button(
				if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF,
				COMMAND_SHUFFLE, getString(Res.string.action_shuffle)
			),
			button(
				when (repeat) {
					Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL
					Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE
					else -> CommandButton.ICON_REPEAT_OFF
				},
				COMMAND_REPEAT, getString(Res.string.action_repeat)
			),
			button(CommandButton.ICON_RADIO, COMMAND_INSTANT_MIX, getString(Res.string.action_instant_mix))
		)
	}

	/** A successful menu action, telling the host to do [key] (with [value]) next. */
	private fun result(key: String, value: String?) =
		SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putString(key, value) })

	private fun toggleStar() {
		val id = currentSongId.value ?: return
		scope.launch {
			runCatching {
				songRepository.setSongStarred(id, !songRepository.observeSongStarred(id).first())
			}
		}
	}

	/** The queue the app last saved, for a media button press that finds the player empty. */
	private suspend fun savedQueue(): MediaSession.MediaItemsWithStartPosition? {
		val state = stateRepository.load()?.takeIf { it.queue.isNotEmpty() } ?: return null
		mediaSession?.player?.apply {
			shuffleModeEnabled = state.isShuffleEnabled
			repeatMode = state.repeatMode
		}
		val index = state.currentIndex.coerceIn(state.queue.indices)
		return MediaSession.MediaItemsWithStartPosition(
			state.queue.map {
				it.toMediaItem(sessionManager)
			},
			index,
			(state.progress * state.queue[index].duration.inWholeMilliseconds).toLong()
		)
	}

	/**
	 * Starts the service for a media button only if there's a saved queue to resume: Media3 starts
	 * it in the foreground, and with nothing to play no notification ever comes and Android
	 * kills the app with ForegroundServiceDidNotStartInTimeException.
	 */
	class ButtonReceiver : MediaButtonReceiver(), KoinComponent {
		private val stateRepository: PlayerStateRepository by inject()

		override fun shouldStartForegroundService(context: Context, intent: Intent) =
			stateRepository.hasSavedQueue
	}

	/** Runs [block] in the service's scope, for the session callbacks that answer later. */
	private fun <T> future(block: suspend () -> T): ListenableFuture<T> =
		SettableFuture.create<T>().also { result ->
			serviceScope.launch {
				try {
					result.set(block())
				} catch (e: Exception) {
					result.setException(e)
				}
			}
		}

	/** The car's picks carry no stream: [PlaybackLibrary] turns them into the songs to play. */
	private fun MediaItem.fromBrowser() = localConfiguration == null

	private inner class SessionCallback : MediaLibrarySession.Callback {
		override fun onPlaybackResumption(
			mediaSession: MediaSession,
			controller: MediaSession.ControllerInfo,
			isForPlayback: Boolean
		): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = future {
			savedQueue() ?: throw UnsupportedOperationException("no saved queue")
		}

		override fun onConnect(
			session: MediaSession,
			controller: MediaSession.ControllerInfo
		): MediaSession.ConnectionResult {
			val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
				.buildUpon()
				.add(SessionCommand(COMMAND_STAR, Bundle.EMPTY))
				.add(SessionCommand(COMMAND_SHUFFLE, Bundle.EMPTY))
				.add(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
				.add(SessionCommand(COMMAND_INSTANT_MIX, Bundle.EMPTY))
				.apply {
					PlaybackLibrary.MENU_COMMANDS.forEach { add(SessionCommand(it, Bundle.EMPTY)) }
				}
				.build()

			return MediaSession.ConnectionResult.accept(
				sessionCommands,
				MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS
			)
		}

		override fun onCustomCommand(
			session: MediaSession,
			controller: MediaSession.ControllerInfo,
			customCommand: SessionCommand,
			args: Bundle
		): ListenableFuture<SessionResult> {
			val id = args.getString(MediaConstants.EXTRA_KEY_MEDIA_ID).orEmpty()
			when (val action = customCommand.customAction) {
				COMMAND_STAR -> toggleStar()
				COMMAND_SHUFFLE -> session.player.run { shuffleModeEnabled = !shuffleModeEnabled }
				COMMAND_REPEAT -> session.player.run {
					repeatMode = when (repeatMode) {
						Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
						Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
						else -> Player.REPEAT_MODE_OFF
					}
				}
				COMMAND_INSTANT_MIX -> get<MediaPlayerViewModel>().uiState.value.currentSong?.let {
					get<MediaPlayerViewModel>().playInstantMix(it.id, it.title, it)
				}
				// through the player view model, like the app's own menus: queued songs move
				// rather than repeat, and offline only the stored ones join
				PlaybackLibrary.PLAY_NEXT, PlaybackLibrary.ADD_TO_QUEUE -> return future {
					val songs = library.songsOf(id)
					val player = get<MediaPlayerViewModel>()
					val next = action == PlaybackLibrary.PLAY_NEXT
					if (next) player.playNext(songs) else player.addToQueue(songs)
					val notice = if (next) Res.string.notice_play_next else Res.string.notice_added_to_queue
					result(PlaybackLibrary.RESULT_MESSAGE, getString(notice))
				}
				// played as a pick would be, and the host shows it playing
				PlaybackLibrary.SHUFFLE_ITEM -> return future {
					val shuffled = MediaItem.Builder().setMediaId(PlaybackLibrary.shuffled(id)).build()
					val (items, start) = library.play(shuffled)
						?: return@future SessionResult(SessionError.ERROR_BAD_VALUE)
					session.player.run {
						setMediaItems(items, start, C.TIME_UNSET)
						prepare()
						play()
					}
					result(PlaybackLibrary.RESULT_SHOW_PLAYING_ITEM, null)
				}
				// a song's album
				PlaybackLibrary.GO_TO_ALBUM -> return future {
					library.albumOf(id)?.let { result(PlaybackLibrary.RESULT_BROWSE_NODE, it) }
						?: SessionResult(SessionError.ERROR_BAD_VALUE)
				}
			}
			return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
		}

		override fun onGetLibraryRoot(
			session: MediaLibrarySession,
			browser: MediaSession.ControllerInfo,
			params: LibraryParams?
		): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
			LibraryResult.ofItem(
				library.root(),
				LibraryParams.Builder().setExtras(PlaybackLibrary.rootExtras).build()
			)
		)

		override fun onGetItem(
			session: MediaLibrarySession,
			browser: MediaSession.ControllerInfo,
			mediaId: String
		): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
			if (mediaId == PlaybackLibrary.ROOT) LibraryResult.ofItem(library.root(), null)
			else LibraryResult.ofError(SessionError.ERROR_NOT_SUPPORTED)
		)

		// children are loaded fresh on each request, nothing to track
		override fun onSubscribe(
			session: MediaLibrarySession,
			browser: MediaSession.ControllerInfo,
			parentId: String,
			params: LibraryParams?
		): ListenableFuture<LibraryResult<Void>> = Futures.immediateFuture(LibraryResult.ofVoid())

		override fun onGetChildren(
			session: MediaLibrarySession,
			browser: MediaSession.ControllerInfo,
			parentId: String,
			page: Int,
			pageSize: Int,
			params: LibraryParams?
		): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
			if (!sessionManager.isLoggedIn.value) {
				LibraryResult.ofError(signedOutError())
			} else {
				LibraryResult.ofItemList(library.children(parentId).page(page, pageSize), params)
			}
		}

		override fun onSearch(
			session: MediaLibrarySession,
			browser: MediaSession.ControllerInfo,
			query: String,
			params: LibraryParams?
		): ListenableFuture<LibraryResult<Void>> = future {
			val results = library.search(query)
			searchResults = query to results
			session.notifySearchResultChanged(browser, query, results.size, params)
			LibraryResult.ofVoid()
		}

		override fun onGetSearchResult(
			session: MediaLibrarySession,
			browser: MediaSession.ControllerInfo,
			query: String,
			page: Int,
			pageSize: Int,
			params: LibraryParams?
		): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
			val results = searchResults.takeIf { it.first == query }?.second ?: library.search(query)
			LibraryResult.ofItemList(results.page(page, pageSize), params)
		}

		override fun onAddMediaItems(
			mediaSession: MediaSession,
			controller: MediaSession.ControllerInfo,
			mediaItems: List<MediaItem>
		): ListenableFuture<List<MediaItem>> = future {
			mediaItems.flatMap { if (it.fromBrowser()) library.play(it)?.first.orEmpty() else listOf(it) }
		}

		override fun onSetMediaItems(
			mediaSession: MediaSession,
			controller: MediaSession.ControllerInfo,
			mediaItems: List<MediaItem>,
			startIndex: Int,
			startPositionMs: Long
		): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
			val picked = mediaItems.singleOrNull()?.takeIf { it.fromBrowser() }
				?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
			return future {
				library.play(picked)?.let { (items, start) ->
					MediaSession.MediaItemsWithStartPosition(items, start, C.TIME_UNSET)
				}
					// "play music" without saying what: carry on with the saved queue
					?: savedQueue()
					?: throw UnsupportedOperationException("nothing to play for ${picked.mediaId}")
			}
		}
	}

	/**
	 * Browsing while signed out. Android Automotive has no phone to sign in on: there the error
	 * carries the login screen as its resolution, which the host shows as a button.
	 */
	private suspend fun signedOutError(): SessionError {
		if (!packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) {
			return SessionError(
				SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED,
				getString(Res.string.info_sign_in_on_phone)
			)
		}
		val login = PendingIntent.getActivity(
			this,
			0,
			Intent(Intent.ACTION_APPLICATION_PREFERENCES).setPackage(packageName),
			PendingIntent.FLAG_IMMUTABLE
		)
		return SessionError(
			SessionError.ERROR_SESSION_AUTHENTICATION_EXPIRED,
			getString(Res.string.info_log_in_to_browse),
			Bundle().apply {
				putString(
					MediaConstants.EXTRAS_KEY_ERROR_RESOLUTION_ACTION_LABEL_COMPAT,
					getString(Res.string.action_log_in)
				)
				putParcelable(MediaConstants.EXTRAS_KEY_ERROR_RESOLUTION_ACTION_INTENT_COMPAT, login)
			}
		)
	}

	// Applies the chosen equaliser mode
	private fun applyEqualiserMode(mode: EqualiserMode, sessionId: Int) {
		closeAudioEffectSession(audioEffectSessionId)
		releaseEqualiser()

		when (mode) {
			EqualiserMode.BuiltIn -> makeEqualiser(sessionId)
			EqualiserMode.External -> openAudioEffectSession(sessionId)
			EqualiserMode.Disabled -> Unit
		}
	}

	private fun releaseEqualiser() {
		equaliser?.release()
		equaliser = null
	}

	// Announces our audio session to the system so external equalizer apps can attach effects to it
	private fun openAudioEffectSession(sessionId: Int) {
		if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
		audioEffectSessionId = sessionId
		sendBroadcast(
			Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
				putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
				putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
				putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
			}
		)
	}

	// Tells external equalizer apps our audio session is going away so they can release their effects
	private fun closeAudioEffectSession(sessionId: Int) {
		if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
		sendBroadcast(
			Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
				putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
				putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
			}
		)
		audioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
	}

	private fun makeEqualiser(sessionId: Int) {
		releaseEqualiser()
		try {
			val equaliser = Equalizer(0, sessionId).apply {
				enabled = true
			}

			this.equaliser = equaliser

			val bandLowerRange = equaliser.bandLevelRange.firstOrNull()?.toFloat() ?: -1500f
			val bandUpperRange = equaliser.bandLevelRange.lastOrNull()?.toFloat() ?: 1500f
			val bandCount = equaliser.numberOfBands.toInt()
			val bandFrequencies = List(bandCount) { equaliser.getCenterFreq(it.toShort()) / 1000 }

			scope.launch {
				equaliserManager.setConfig(
					equaliserManager.config.value.copy(
						bandLowerRange = bandLowerRange,
						bandUpperRange = bandUpperRange,
						bandCount = bandCount,
						bandFrequencies = bandFrequencies
					)
				)
			}

			updateEqualiser()
		} catch (ex: Exception) {
			Logger.e("PlaybackService", "error while configuring eq", ex)
		}
	}

	private fun updateEqualiser() {
		val equaliser = equaliser ?: return
		val config = equaliserManager.config.value
		try {
			// reset all band levels first in case an item in
			// config.bandLevels was removed (e.g. user presses
			// reset in the equaliser settings)
			repeat(equaliser.numberOfBands.toInt()) { band ->
				equaliser.setBandLevel(band.toShort(), 0)
			}
			config.bandLevels.forEach { (band, level) ->
				equaliser.setBandLevel(band.toShort(), level.toInt().toShort())
			}
		} catch (ex: Exception) {
			Logger.e("PlaybackService", "error while setting eq band levels", ex)
		}
	}

	companion object {
		const val COMMAND_STAR = "COMMAND_STAR"
		private const val COMMAND_SHUFFLE = "COMMAND_SHUFFLE"
		private const val COMMAND_REPEAT = "COMMAND_REPEAT"
		private const val COMMAND_INSTANT_MIX = "COMMAND_INSTANT_MIX"

		fun makeStarButton(starred: Boolean): CommandButton {
			val icon = if (starred) {
				CommandButton.ICON_STAR_FILLED
			} else {
				CommandButton.ICON_STAR_UNFILLED
			}
			return CommandButton.Builder(icon)
				.setDisplayName(if (starred) "Unstar" else "Star")
				.setSessionCommand(SessionCommand(COMMAND_STAR, Bundle.EMPTY))
				.build()
		}

		fun newSessionToken(context: Context): SessionToken {
			return SessionToken(context, ComponentName(context, PlaybackService::class.java))
		}
	}
}

@UnstableApi
class AndroidMediaPlayerViewModel(
	stateRepository: PlayerStateRepository,
	songRepository: SongRepository,
	downloadManager: DownloadManager,
	connectivityManager: ConnectivityManager,
	preferenceManager: PreferenceManager,
	queueSyncManager: QueueSyncManager,
	private val audioGainManager: AudioGainManager,
	private val application: Application,
	private val albumDao: AlbumDao,
	private val sessionManager: SessionManager,
	private val audioFetcher: AudioFetcher,
	override val snackBarManager: SnackBarManager
) : MediaPlayerViewModel(
	stateRepository = stateRepository,
	songRepository = songRepository,
	connectivityManager = connectivityManager,
	downloadManager = downloadManager,
	preferenceManager = preferenceManager,
	queueSyncManager = queueSyncManager
) {
	private var controller: MediaController? = null
	private var controllerFuture: ListenableFuture<MediaController>? = null
	private val equaliserManager: EqualiserManager by inject()

	private var loadingCollectionId: String? = null

	private var pendingSyncState: PlayerUiState? = null

	/** The running progress poller; at most one is ever active. */
	private var progressJob: Job? = null

	/** Nudges the player when a song fails to make progress; see [stalled]. */
	private var stallJob: Job? = null

	/** Looks up the songs of a queue another controller set; see [followQueue]. */
	private var followJob: Job? = null

	/** How long a song may sit without progress before the watchdog re-drives the source. */
	private val stallNudgeAfter = 5.seconds

	init {
		connectToService()
		viewModelScope.launch {
			uiVisible.collect { visible ->
				if (!visible) return@collect
				updateProgress()
				if (controller?.isPlaying == true) startProgressLoop()
			}
		}
		viewModelScope.launch {
			AndroidAudioSinkTracker.state.collect { sink ->
				enrichPlaybackDetails(sink)
			}
		}
	}

	private fun connectToService() {
		viewModelScope.launch {
			val sessionToken = PlaybackService.newSessionToken(application)
			controllerFuture = MediaController.Builder(application, sessionToken).buildAsync()
			controllerFuture?.addListener({
				controller = controllerFuture?.get()
				setupController()
			}, MoreExecutors.directExecutor())
		}
	}

	private fun setupController() {
		viewModelScope.launch {
			controller?.apply {
				addListener(object : Player.Listener {
					// the queue replaced: start from a song that plays (skips come below)
					override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
						updatePlaybackState()
						if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
							skipUnavailableSong()
						}
					}

					// skipped into or reached a song that can't play: move on from it
					override fun onPositionDiscontinuity(
						oldPosition: Player.PositionInfo,
						newPosition: Player.PositionInfo,
						reason: Int
					) {
						if (oldPosition.mediaItemIndex == newPosition.mediaItemIndex) return
						if (reason != Player.DISCONTINUITY_REASON_SEEK &&
							reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION
						) return
						skipUnavailableSong(
							oldPosition,
							ended = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
						)
					}

					// offline, a song with no stored copy fails at once: move on to one that has
					override fun onPlayerError(error: PlaybackException) {
						val song = _uiState.value.currentSong ?: return
						if (!isUnavailable(song)) return
						skipUnavailableSong()
						// paused: nothing left to play
						if (controller?.playWhenReady == true) controller?.prepare()
					}

					override fun onIsPlayingChanged(isPlaying: Boolean) {
						if (isPlaying) startProgressLoop()

						val currentSong = _uiState.value.currentSong
						val displayArtist = currentSong?.artists?.joinToString { it.name }
							?.ifBlank { currentSong.artistName }

						val intent =
							Intent("${application.packageName}.NOW_PLAYING_UPDATED").apply {
								setPackage(application.packageName)
								putExtra("isPlaying", isPlaying)
								putExtra(
									"title",
									currentSong?.title ?: "Unknown song"
								)
								putExtra(
									"artist",
									displayArtist ?: "Unknown artist"
								)
								putExtra(
									"artUrl",
									currentSong?.coverArtId?.let {
										sessionManager.getCoverArtUrl(it, COVER_ART_MEDIUM)
									})
							}

						application.sendBroadcast(intent)
						stalled()
						updatePlaybackState()
					}

					// play pressed while buffering doesn't change isPlaying: show it right away
					override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
						updatePlaybackState()
						stalled()
					}

					override fun onPlaybackStateChanged(playbackState: Int) {
						// READY while "playing" but silent is the store fetch starving the decoder
						// (the 2.5s bufferForPlaybackMs is hit and left empty): that's buffering too
						val waiting = playbackState == Player.STATE_BUFFERING ||
							(playbackState == Player.STATE_READY && controller?.playWhenReady == true &&
								controller?.isPlaying == false)
						_uiState.update { it.copy(isLoading = waiting) }
						stalled()
						updatePlaybackState()
					}

					override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
						_uiState.update { it.copy(isShuffleEnabled = shuffleModeEnabled) }
					}

					override fun onRepeatModeChanged(repeatMode: Int) {
						_uiState.update { it.copy(repeatMode = repeatMode) }
					}

					override fun onTracksChanged(tracks: Tracks) {
						updatePlaybackProperties(tracks)
					}

					override fun onTimelineChanged(timeline: Timeline, reason: Int) {
						followQueue()
						updatePlaybackState()
					}
				})
				updatePlaybackState()
				updatePlaybackProperties(currentTracks)

				pendingSyncState?.let { state ->
					syncPlayerWithState(state)
					pendingSyncState = null
				}
			}
		}
	}

	/** Explicit songs being skipped, and offline, songs with no stored copy (see [canPlay]). */
	private fun isUnavailable(song: DomainSong) = isExplicit(song) || !canPlay(song)

	/**
	 * Moves on from a current song that can't play to the next one that can, in the order
	 * playback moves (see [nextPlayable]). With none, playback goes back to the song it came
	 * [from]: paused at its start when that one [ended] (it stops after it), else where it was,
	 * as if a Next with nowhere to go (the notification's, the car's) never happened.
	 */
	private fun skipUnavailableSong(from: Player.PositionInfo? = null, ended: Boolean = false) {
		val player = controller ?: return
		val queue = _uiState.value.queue
		val current = player.currentMediaItemIndex
		// the queue state not caught up with the player yet (followQueue)
		if (queue.size != player.mediaItemCount) return
		if (!isUnavailable(queue.getOrNull(current) ?: return)) return
		val next = nextPlayable(
			listOf(current) + player.upcoming().take(queue.size - 1),
			::isUnavailable
		)
		val back = from?.takeIf {
			it.mediaItemIndex in queue.indices && !isUnavailable(queue[it.mediaItemIndex])
		}
		when {
			next != null -> player.seekTo(next, 0L)
			back != null -> {
				player.seekTo(back.mediaItemIndex, if (ended) 0L else back.positionMs)
				if (ended) player.pause()
			}

			else -> player.pause()
		}
	}

	/**
	 * Adopts a queue another controller put in the player (the car, the assistant, a resumed
	 * session), so skipping, ReplayGain, Autoplay and saving keep working on it. The app's own
	 * edits update the state before the player, so synchronous player callbacks resolve their
	 * new indices against the new queue.
	 */
	private fun followQueue() {
		val player = controller ?: return
		val items = List(player.mediaItemCount) { player.getMediaItemAt(it) }
		val ids = items.map { it.mediaId }
		if (ids == _uiState.value.queue.map { it.id }) return
		followJob?.cancel()
		followJob = viewModelScope.launch {
			val byId = songRepository.getSongsByIds(ids.distinct()).associateBy { it.id }
			val current = controller ?: return@launch
			if (_uiState.value.queue.map { it.id } == ids) return@launch
			if (List(current.mediaItemCount) { current.getMediaItemAt(it).mediaId } != ids) return@launch
			val songs = items.map { item ->
				byId[item.mediaId] ?: radioSong(
					item.mediaId,
					item.mediaMetadata.title?.toString().orEmpty(),
					item.localConfiguration?.uri?.toString().orEmpty()
				)
			}
			val index = if (songs.isEmpty()) -1 else current.currentMediaItemIndex.coerceIn(songs.indices)
			_uiState.update {
				it.copy(queue = songs, currentIndex = index, currentSong = songs.getOrNull(index))
			}
			updatePlaybackState()
		}
	}

	private fun refreshCurrentCollection(albumId: String) {
		if (loadingCollectionId == albumId) return
		loadingCollectionId = albumId

		viewModelScope.launch {
			runCatching {
				val album = albumDao.getAlbumById(albumId)

				_uiState.update { it.copy(currentCollection = album?.toDomainModel()) }
			}.onFailure {
				loadingCollectionId = null
			}
		}
	}

	private fun updatePlaybackState() {
		val controller = controller ?: return
		val index = controller.currentMediaItemIndex
		if (index == C.INDEX_UNSET) return

		val currentSong = _uiState.value.queue.getOrNull(index)
		// first, so the state saved for this pause or track change has its position
		updateProgress()

		val derivedCollection = currentSong?.let { song ->
			val stateCollection = _uiState.value.currentCollection

			if (stateCollection?.id == song.albumId.toString()) {
				stateCollection
			} else {
				refreshCurrentCollection(song.albumId.toString())
				null
			}
		}

		_uiState.update { state ->
			state.copy(
				currentIndex = index,
				currentSong = currentSong,
				currentCollection = derivedCollection ?: state.currentCollection,
				isPaused = !controller.playWhenReady,
				isShuffleEnabled = controller.shuffleModeEnabled,
				repeatMode = controller.repeatMode
			)
		}
		applyAudioGain()
	}

	private fun applyAudioGain() {
		audioGainManager.setAmplifierValues(preferenceManager.rgAmpGain, preferenceManager.ampGain)

		if (preferenceManager.replayGainMode != ReplayGainMode.Off) {
			val currentSong = _uiState.value.currentSong
			val replayGain = currentSong?.replayGain

			if (replayGain != null) {
				audioGainManager.setReplayGainMetadata(replayGain)

				if (preferenceManager.replayGainMode != ReplayGainMode.Dynamic) {
					audioGainManager.applyGainMode(preferenceManager.replayGainMode)
				} else {
					if (_uiState.value.queue.all { it.albumId == currentSong.albumId }) {
						audioGainManager.applyGainMode(ReplayGainMode.Album)
					} else {
						audioGainManager.applyGainMode(ReplayGainMode.Track)
					}
				}
			} else {
				audioGainManager.setReplayGainMetadata(null)
			}
		} else {
			audioGainManager.resetGain()
		}
		enrichPlaybackDetails()
	}

	override fun syncPlayerWithState(state: PlayerUiState) {
		viewModelScope.launch {
			val player = controller

			if (player == null) {
				pendingSyncState = state
				return@launch
			}

			if (state.queue.isEmpty() || player.mediaItemCount > 0) {
				updatePlaybackState()
				return@launch
			}

			val mediaItems = withContext(Dispatchers.Default) {
				state.queue.map { it.toMediaItem() }
			}

			player.setMediaItems(mediaItems)

			player.shuffleModeEnabled = state.isShuffleEnabled
			player.repeatMode = state.repeatMode
			player.playbackParameters = PlaybackParameters(state.playbackSpeed)

			val index = if (state.currentIndex in mediaItems.indices) state.currentIndex else 0

			val songDurationMs = state.queue.getOrNull(index)?.duration?.inWholeMilliseconds ?: 0L

			val position = if (songDurationMs > 0) {
				(state.progress * songDurationMs).toLong()
			} else {
				0L
			}

			player.seekTo(index, position)
			player.prepare()
			if (!state.isPaused) {
				player.play()
			}
		}
	}

	private fun startProgressLoop() {
		// re-buffering or a play/pause race can fire onIsPlayingChanged(true)
		// again while a poller is already running; only ever keep one.
		// Off screen nothing shows the position: events (pause, track change) update it instead
		if (progressJob?.isActive == true || !uiVisible.value) return
		progressJob = viewModelScope.launch {
			while (controller?.isPlaying == true && uiVisible.value) {
				val player = controller ?: break
				val duration = player.duration
				if (duration > 0) {
					val progress =
						(player.currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
					_uiState.update { it.copy(progress = progress) }
				}
				delay(200.milliseconds)
			}
		}
	}

	private fun updateProgress() {
		controller?.let { player ->
			val duration = player.duration
			val pos = player.currentPosition
			val progress = when {
				duration > 0 -> (pos.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
				// a new track whose length isn't known yet: not the last one's position
				pos == 0L -> 0f
				else -> return
			}
			_uiState.update { it.copy(progress = progress) }
		}
	}

	/**
	 * A song that should be playing but isn't: the store fetch feeding the decoder is trickling
	 * on a slow network (see StoreDataSource), so ExoPlayer sits BUFFERING at 0:00 or READY and
	 * silent — both with no position/buffer progress. Arm a recheck; after [stallNudgeAfter],
	 * if playback still hasn't moved, kill the stale fetch on its own thread and re-drive the
	 * source the same way pause+resume does by hand. ExoPlayer's error/retry path then opens a
	 * fresh fetch on a new connection.
	 */
	private fun stalled() {
		stallJob?.cancel()
		val player = controller
		if (player?.playWhenReady != true) return
		if (player.playbackState == Player.STATE_ENDED) return
		val before = PlaybackProgress(player.currentPosition, player.bufferedPosition)
		stallJob = viewModelScope.launch {
			delay(stallNudgeAfter)
			val controller = controller ?: return@launch
			// still silent: the fetch is stuck on its own thread (a join would never return) —
			// cancel it so the next open starts fresh, then re-drive the loader
			if (controller.playWhenReady && isStalled(
					before,
					PlaybackProgress(controller.currentPosition, controller.bufferedPosition),
					controller.playbackState == Player.STATE_ENDED,
				)
			) {
				Logger.w("MediaPlayer", "Playback stalled, nudging ${controller.currentMediaItem?.mediaId}")
				_uiState.value.currentSong?.id?.let(audioFetcher::cancelStream)
				controller.pause()
				controller.seekTo(controller.currentPosition)
				controller.play()
			}
		}
	}

	@OptIn(UnstableApi::class)
	private fun updatePlaybackProperties(tracks: Tracks) {
		val audioGroup =
			tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
		if (audioGroup != null) {
			for (i in 0 until audioGroup.length) {
				if (audioGroup.isTrackSelected(i)) {
					val format = audioGroup.getTrackFormat(i)
					Logger.i("MediaPlayer", "Active Track Format: $format")
					val songId = _uiState.value.currentSong?.id ?: return
					_uiState.update { state ->
						val current = state.playbackDetails?.takeIf { it.songId == songId }
							?: PlaybackDetails(songId = songId)
						state.copy(
							playbackDetails = current.copy(
								codec = formatCodecName(format.sampleMimeType, format.containerMimeType) ?: current.codec,
								bitrateKbps = format.bitrate.takeIf { it > 0 }?.let { it / 1000 } ?: current.bitrateKbps,
								sampleRateHz = format.sampleRate.takeIf { it > 0 } ?: current.sampleRateHz,
								channelCount = format.channelCount.takeIf { it > 0 } ?: current.channelCount
							)
						)
					}
					break
				}
			}
		}
		enrichPlaybackDetails()
	}

	override fun requestedQuality(): AudioQuality {
		val isCellular = connectivityManager.isCellular.value
		val bitrate = if (preferenceManager.isAdvancedTranscodingActive) {
			if (isCellular) preferenceManager.customMaxBitrateCellular else preferenceManager.customMaxBitrateWifi
		} else {
			if (isCellular) preferenceManager.streamingQualityCellular.bitrateAndroid else preferenceManager.streamingQualityWifi.bitrateAndroid
		}
		val container = if (preferenceManager.isAdvancedTranscodingActive) {
			if (isCellular) preferenceManager.customFormatCellular else preferenceManager.customFormatWifi
		} else {
			if (isCellular) preferenceManager.streamingQualityCellular.containerAndroid else preferenceManager.streamingQualityWifi.containerAndroid
		}
		return AudioQuality.of(container, bitrate)
	}

	private fun computeReplayGainDescription(): String? {
		if (preferenceManager.replayGainMode == ReplayGainMode.Off) return null
		val currentSong = _uiState.value.currentSong ?: return null
		val rg = currentSong.replayGain ?: return null
		val mode = if (preferenceManager.replayGainMode == ReplayGainMode.Dynamic) {
			if (_uiState.value.queue.all { it.albumId == currentSong.albumId }) ReplayGainMode.Album else ReplayGainMode.Track
		} else {
			preferenceManager.replayGainMode
		}
		val gain = rg.effectiveGain(mode)
		val sign = if (gain > 0) "+" else ""
		val rounded = (gain * 10).roundToInt() / 10.0
		return "${mode.name} $sign$rounded dB"
	}

	private fun enrichPlaybackDetails(sink: AndroidAudioSinkState = AndroidAudioSinkTracker.state.value) {
		val song = _uiState.value.currentSong ?: return
		val songId = song.id
		if (sink.songId != null && sink.songId != songId) return
		_uiState.update { state ->
			val current = state.playbackDetails?.takeIf { it.songId == songId } ?: return@update state
			val rgDesc = computeReplayGainDescription()
			val eqDesc = when (equaliserManager.config.value.mode) {
				EqualiserMode.BuiltIn -> "Built-in"
				EqualiserMode.External -> "External session"
				EqualiserMode.Disabled -> null
			}
			val outDevice = currentAudioOutputDevice(application)
			state.copy(
				playbackDetails = current.copy(
					decoder = sink.decoder ?: current.decoder,
					pcmFormat = sink.pcmFormat ?: current.pcmFormat,
					outputFormat = sink.outputFormat ?: current.outputFormat,
					isOffloaded = sink.isOffloaded,
					outputDevice = outDevice ?: current.outputDevice,
					replayGain = rgDesc,
					equalizer = eqDesc
				)
			)
		}
	}




	override fun insertIntoQueue(index: Int, songs: List<DomainSong>) {
		viewModelScope.launch {
			_uiState.update { it.withInserted(index, songs) }
			controller?.addMediaItems(index, songs.map { it.toMediaItem() })
		}
	}

	override fun removeFromQueue(index: Int) {
		viewModelScope.launch {
			_uiState.update { it.withRemoved(index) }
			controller?.removeMediaItem(index)
		}
	}

	override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
		viewModelScope.launch {
			_uiState.update { it.withMoved(fromIndex, toIndex) }
			controller?.moveMediaItem(fromIndex, toIndex)
		}
	}

	override fun clearQueue() {
		viewModelScope.launch {
			_uiState.update {
				it.copy(
					queue = emptyList(),
					currentSong = null,
					currentIndex = -1,
					progress = 0f
				)
			}
			controller?.clearMediaItems()
		}
	}

	override fun playAt(index: Int) {
		viewModelScope.launch {
			controller?.let { player ->
				if (index in 0 until player.mediaItemCount) {
					player.seekTo(index, 0L)
					player.play()
				}
			}
		}
	}



	override fun playRadio(radio: DomainRadio) {
		viewModelScope.launch {
			val radioId = "radio_${radio.name.hashCode()}"
			val dummyRadioSong = radioSong(radioId, radio.name, radio.streamUrl)

			val metadata = MediaMetadata.Builder()
				.setTitle(radio.name)
				.setArtist("Live Radio")
				.setIsPlayable(true)
				.build()

			val mediaItem = MediaItem.Builder()
				.setUri(radio.streamUrl)
				.setMediaId("radio_${radio.name.hashCode()}")
				.setMediaMetadata(metadata)
				.setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
				.build()

			controller?.let { player ->
				player.stop()
				player.clearMediaItems()
				player.setMediaItem(mediaItem)
				player.prepare()
				player.play()
			}

			_uiState.update { state ->
				state.copy(
					queue = listOf(dummyRadioSong),
					currentIndex = 0,
					currentSong = dummyRadioSong,
					isLoading = true
				)
			}
		}
	}

	override fun shufflePlay(collection: DomainSongCollection) {
		val playable = playable(collection.songs).ifEmpty { return }
		playLog.recordCollection(collection)
		viewModelScope.launch {
			val (shuffledSongs, mediaItems) = withContext(Dispatchers.Default) {
				val songs = playable.shuffled()
				songs to songs.map { it.toMediaItem() }
			}

			controller?.let { player ->
				player.shuffleModeEnabled = false
				player.setMediaItems(mediaItems, 0, 0L)
				player.prepare()
				player.play()
			}

			_uiState.update { state ->
				state.copy(
					queue = shuffledSongs,
					currentIndex = 0,
					currentSong = shuffledSongs.firstOrNull()
				)
			}
		}
	}

	override fun pause() {
		viewModelScope.launch(Dispatchers.Main.immediate) {
			controller?.pause()
		}
	}

	override fun resume() {
		viewModelScope.launch(Dispatchers.Main.immediate) {
			controller?.play()
		}
	}

	override fun next() {
		viewModelScope.launch(Dispatchers.Main.immediate) {
			val player = controller ?: return@launch
			val queue = _uiState.value.queue
			// the queue state not caught up with the player yet (followQueue): a plain skip
			if (queue.size != player.mediaItemCount) {
				if (player.hasNextMediaItem()) player.seekToNextMediaItem()
				return@launch
			}
			// straight to the next song that plays: with none, this one goes on
			val upcoming = player.upcoming().take(queue.size).toList()
			val next = nextPlayable(upcoming, ::isUnavailable) ?: return@launch
			player.seekTo(next, 0L)
			player.play()
		}
	}

	override fun previous() {
		viewModelScope.launch(Dispatchers.Main.immediate) {
			val controller = controller ?: return@launch
			if (controller.hasPreviousMediaItem() && controller.currentPosition <= 1000) {
				controller.seekToPreviousMediaItem()
			} else {
				controller.seekTo(0)
				controller.play()
			}
		}
	}

	override fun toggleShuffle() {
		viewModelScope.launch {
			controller?.let { player ->
				player.shuffleModeEnabled = !player.shuffleModeEnabled
			}
		}
	}

	override fun toggleRepeat() {
		viewModelScope.launch {
			controller?.let { player ->
				player.repeatMode = when (player.repeatMode) {
					Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
					Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
					else -> Player.REPEAT_MODE_OFF
				}
			}
		}
	}

	override fun seek(normalized: Float) {
		viewModelScope.launch(Dispatchers.Main.immediate) {
			controller?.let {
				val target = (it.duration * normalized).toLong()
				it.seekTo(target)
				_uiState.update { state ->
					state.copy(progress = normalized)
				}
			}
		}
	}

	override fun onCleared() {
		viewModelScope.launch {
			super.onCleared()
			controllerFuture?.let { MediaController.releaseFuture(it) }
		}
	}

	override fun setPlaybackSpeed(value: Float) {
		viewModelScope.launch {
			controller?.setPlaybackSpeed(value)
		}
		_uiState.update { it.copy(playbackSpeed = value) }
	}

	private fun DomainSong.toMediaItem() = toMediaItem(sessionManager)
}

/**
 * Counts streamed bytes as the player reads them, so nothing is counted ahead of playback.
 * The Ktor stats plugin leaves stream requests to this.
 */
@OptIn(UnstableApi::class)
private class StreamStatsListener(private val stats: NetworkStatsManager) : TransferListener {
	private val transfers = ConcurrentHashMap<DataSource, NetworkStatsManager.AudioTransfer>()

	override fun onTransferInitializing(source: DataSource, spec: DataSpec, isNetwork: Boolean) {}

	override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
		if (!isNetwork) return
		val uri = dataSpec.uri
		val contentType = source.responseHeaders.entries
			.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value?.firstOrNull()
		transfers[source] = stats.AudioTransfer(
			TransferCategory.STREAM,
			uri.getQueryParameter("id"),
			uri.getQueryParameter("format"),
			uri.getQueryParameter("maxBitRate"),
			contentType?.substringBefore(';')?.trim()
		)
	}

	override fun onBytesTransferred(
		source: DataSource,
		dataSpec: DataSpec,
		isNetwork: Boolean,
		bytesTransferred: Int
	) {
		if (isNetwork) transfers[source]?.add(bytesTransferred.toLong())
	}

	override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {
		transfers.remove(source)?.end()
	}
}

/** One page of a browser's request; older hosts ask for everything as page 0 of MAX_VALUE. */
private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> =
	drop((page.toLong() * pageSize).coerceAtMost(size.toLong()).toInt()).take(pageSize)

/**
 * The queue indices after the current one, in the order playback moves on (shuffled, round
 * again forever on repeat all). Repeating one song still moves on when skipped.
 */
private fun Player.upcoming(): Sequence<Int> {
	val timeline = currentTimeline
	val from = currentMediaItemIndex
	if (timeline.isEmpty || from == C.INDEX_UNSET) return emptySequence()
	val mode = repeatMode.takeIf { it != Player.REPEAT_MODE_ONE } ?: Player.REPEAT_MODE_OFF
	return generateSequence(from) { timeline.getNextWindowIndex(it, mode, shuffleModeEnabled) }
		.drop(1)
		.takeWhile { it != C.INDEX_UNSET }
}

/** A live radio stream as a queue entry: [id] starts with `radio_`, [url] is the stream. */
internal fun radioSong(id: String, name: String, url: String) = DomainSong(
	id = id,
	title = name,
	artistName = "Live Radio",
	albumId = "radio_album",
	albumTitle = "Live Stream",
	duration = Duration.ZERO,
	trackNumber = 1,
	coverArtId = null,
	artistId = "",
	parentId = "",
	comment = null,
	discNumber = null,
	isrc = emptyList(),
	year = null,
	genre = null,
	genres = emptyList(),
	moods = emptyList(),
	bpm = null,
	contributors = emptyList(),
	playCount = 0,
	userRating = 0,
	averageRating = null,
	bitRate = null,
	bitDepth = null,
	sampleRate = null,
	audioChannelCount = null,
	replayGain = null,
	fileSize = 0,
	fileExtension = "",
	mimeType = "",
	filePath = url,
	starredAt = null,
	musicBrainzId = null,
	explicitStatus = DomainExplicitStatus.Unknown,
	artists = emptyList(),
	albumArtists = emptyList(),
	isExternal = false
)

internal fun DomainSong.toMediaItem(sessionManager: SessionManager): MediaItem {
	val displayArtist = artists.joinToString { it.name }.ifBlank { artistName }
	val albumArtistName = albumArtists.joinToString { it.name }.ifBlank { artistName }

	val metadataBuilder = MediaMetadata.Builder()
		.setTitle(title)
		.setSubtitle(displayArtist)
		.setArtist(displayArtist)
		.setAlbumArtist(albumArtistName)
		.setAlbumTitle(albumTitle)
		.setDurationMs(duration.inWholeMilliseconds)
		.setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)

	// a content URI: car hosts load nothing else, and the server URL carries the login
	metadataBuilder.setArtworkUri(coverArtId?.let(CoverArtProvider::uri))

	val metadata = metadataBuilder.build()

	val uri = when {
		id.startsWith("radio_") && !filePath.isNullOrEmpty() -> {
			filePath.toUri()
		}

		// resolved when played: from the store (downloads too), or streamed at the then
		// network's quality
		else -> songUri(id, fileExtension)
	}

	val builder = MediaItem.Builder()
		.setUri(uri)
		.setMediaId(id)
		.setMediaMetadata(metadata)

	if (id.startsWith("radio_")) {
		builder.setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
	}

	return builder.build()
}

/** The URL to stream song [id] from, and the [AudioQuality] it comes at. */
private fun streamSource(
	id: String,
	sessionManager: SessionManager,
	connectivityManager: ConnectivityManager,
	preferenceManager: PreferenceManager,
): Pair<Uri, AudioQuality> {
	val isCellular = connectivityManager.isCellular.value
	val bitrate = if (preferenceManager.isAdvancedTranscodingActive) {
		if (isCellular) preferenceManager.customMaxBitrateCellular else preferenceManager.customMaxBitrateWifi
	} else {
		if (isCellular) preferenceManager.streamingQualityCellular.bitrateAndroid else preferenceManager.streamingQualityWifi.bitrateAndroid
	}
	val container = if (preferenceManager.isAdvancedTranscodingActive) {
		if (isCellular) preferenceManager.customFormatCellular else preferenceManager.customFormatWifi
	} else {
		if (isCellular) preferenceManager.streamingQualityCellular.containerAndroid else preferenceManager.streamingQualityWifi.containerAndroid
	}
	val format = container?.takeIf { it.isNotBlank() }
	val url = sessionManager.api.getStreamUrl(id, bitrate, format, estimateContentLength = true)
	return url.toUri() to AudioQuality.of(format, bitrate)
}

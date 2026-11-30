package eu.depau.loak.shared

import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import eu.depau.loak.di.addSentryBreadcrumb
import eu.depau.loak.domain.manager.PlayLogManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Clock
import androidx.compose.runtime.snapshotFlow
import eu.depau.loak.domain.manager.AudioStore
import eu.depau.loak.domain.manager.ConnectivityManager
import eu.depau.loak.domain.manager.DownloadManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.QueueSyncManager
import eu.depau.loak.domain.manager.toState
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.domain.models.snackbars.PlayerEvent
import eu.depau.loak.domain.manager.VolumeProvider
import eu.depau.loak.domain.models.DomainAlbum
import eu.depau.loak.domain.models.DomainExplicitStatus
import eu.depau.loak.domain.models.DomainRadio
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.domain.models.DomainSongCollection
import eu.depau.loak.domain.models.settings.ExplicitContentPlayback
import eu.depau.loak.domain.models.AudioQuality
import eu.depau.loak.domain.models.PlaybackDetails
import eu.depau.loak.domain.models.PlaybackSource
import eu.depau.loak.domain.models.formatCodecName
import eu.depau.loak.domain.repositories.PlayerStateRepository
import eu.depau.loak.domain.repositories.SongRepository
import eu.depau.loak.ui.core.InstantMix
import eu.depau.loak.ui.core.PlayerUiState
import eu.depau.loak.util.Logger
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_resume
import eu.depau.loak.generated.resources.info_not_available_offline
import eu.depau.loak.generated.resources.notice_nothing_else_downloaded
import eu.depau.loak.generated.resources.notice_skipped_not_downloaded
import eu.depau.loak.generated.resources.title_downloads
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.generated.resources.notice_added_to_queue
import eu.depau.loak.generated.resources.notice_instant_mix
import eu.depau.loak.generated.resources.notice_moved_play_next
import eu.depau.loak.generated.resources.notice_moved_to_end
import eu.depau.loak.generated.resources.notice_no_server_queue
import eu.depau.loak.generated.resources.notice_no_similar_songs
import eu.depau.loak.generated.resources.notice_play_next
import eu.depau.loak.generated.resources.notice_queue_cleared
import eu.depau.loak.generated.resources.notice_player_closed
import org.jetbrains.compose.resources.StringResource
import eu.depau.loak.generated.resources.notice_sonic_path
import eu.depau.loak.generated.resources.notice_queue_loaded
import eu.depau.loak.generated.resources.notice_resume_from_device
import eu.depau.loak.generated.resources.notice_queue_sent
import eu.depau.loak.generated.resources.notice_removed_from_queue
import eu.depau.loak.generated.resources.notice_server_unreachable
import eu.depau.loak.generated.resources.notice_volume_muted
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The slice of the player the domain managers talk to, so they are testable without a real player. */
interface PlayerControl {
	val uiState: StateFlow<PlayerUiState>
	fun pause()
}

/** A point-in-time snapshot of playback progress, used to tell a stall from normal playback. */
data class PlaybackProgress(
	/** Current playback position in the media. */
	val positionMs: Long,
	/** How far ahead of the position playback may run, in ms. */
	val bufferedMs: Long,
)

/**
 * Whether playback has stalled: no audio progress ([PlaybackProgress.positionMs]) and nothing
 * new being buffered between the [before]/[after] snapshots, and the track hasn't ended.
 * Unlike ExoPlayer state checks this is state-free, so it also covers a BUFFERING player whose
 * fetch is trickling nothing in and a READY player that reports isPlaying while frozen — the
 * two faces of a slow network starving the decoder.
 */
internal fun isStalled(
	before: PlaybackProgress,
	after: PlaybackProgress,
	ended: Boolean,
): Boolean = !ended && after.positionMs == before.positionMs && after.bufferedMs == before.bufferedMs

/**
 * The first of [upcoming] that isn't [unavailable], or null, and how many of the songs skipped
 * before it (all of them, with none) are unavailable for not being [downloaded].
 */
internal fun firstPlayable(
	upcoming: List<Int>,
	unavailable: (Int) -> Boolean,
	downloaded: (Int) -> Boolean
): Pair<Int?, Int> {
	val next = upcoming.firstOrNull { !unavailable(it) }
	return next to upcoming.takeWhile { it != next }.count { !downloaded(it) }
}

abstract class MediaPlayerViewModel(
	private val stateRepository: PlayerStateRepository,
	protected val songRepository: SongRepository,
	protected val connectivityManager: ConnectivityManager,
	protected val downloadManager: DownloadManager,
	protected val preferenceManager: PreferenceManager,
	protected val queueSyncManager: QueueSyncManager
) : ViewModel(), KoinComponent, PlayerControl {
	/** Records the playlists and albums started, for Home. */
	protected val playLog: PlayLogManager by inject()
	protected val audioStore: AudioStore by inject()
	private val volumeProvider: VolumeProvider by inject()

	/** Offline, only songs in the audio store (downloaded or cached) can play. */
	protected fun canPlay(song: DomainSong) =
		connectivityManager.isOnline.value || song.id in audioStore.storedSongs.value

	/** [canPlay]'s songs; none left: a snackbar saying so. */
	protected fun playable(songs: List<DomainSong>): List<DomainSong> =
		songs.filter(::canPlay).also {
			if (it.isEmpty() && songs.isNotEmpty()) {
				snackBarManager.notify(Res.string.info_not_available_offline)
			}
		}

	/**
	 * Where Next, or the end of a song, goes: the first of [upcoming] (queue indices, in the
	 * order playback moves) that isn't [unavailable]. Offline that skips the songs that aren't
	 * downloaded, saying how many; with none left it's null, and the snackbar says so, with the
	 * way to the downloads.
	 */
	protected fun nextPlayable(
		upcoming: List<Int>,
		unavailable: (DomainSong) -> Boolean = { !canPlay(it) }
	): Int? {
		val queue = uiState.value.queue
		val (next, skipped) = firstPlayable(
			upcoming,
			unavailable = { unavailable(queue[it]) },
			downloaded = { canPlay(queue[it]) }
		)
		if (skipped > 0) snackBarManager.notify(
			if (next == null) PlayerEvent(
				Res.string.notice_nothing_else_downloaded,
				action = Res.string.title_downloads,
				opens = Screen.Downloads()
			)
			else PlayerEvent(
				null,
				listOf(skipped),
				plural = Res.plurals.notice_skipped_not_downloaded
			)
		)
		return next
	}

	/** [nextPlayable] down the queue from the current song, and round to it on repeat all. */
	protected fun nextPlayable(): Int? {
		val state = uiState.value
		val after = (state.currentIndex + 1 until state.queue.size).toList()
		// 2: repeat all (Media3's REPEAT_MODE_ALL)
		return nextPlayable(
			if (state.repeatMode == 2) after + (0..state.currentIndex) else after
		)
	}


	@Suppress("PropertyName")
	protected val _uiState = MutableStateFlow(PlayerUiState())
	override val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

	protected fun isExplicit(song: DomainSong): Boolean {
		return song.explicitStatus == DomainExplicitStatus.Explicit
			&& preferenceManager.explicitContentPlayback != ExplicitContentPlayback.Allowed
	}

	/**
	 * How many songs to fetch ahead of the current one, by the network class in use. Roaming is
	 * the strictest (a metered, extra-cost connection), then mobile, then wifi; each has its own
	 * read-ahead count preference.
	 */
	protected fun prefetchCount(): Int = when {
		connectivityManager.isRoaming.value -> preferenceManager.prefetchReadAheadRoaming
		connectivityManager.isCellular.value -> preferenceManager.prefetchReadAheadMobile
		else -> preferenceManager.prefetchReadAheadWifi
	}

	/** The [syncKey] the server last saw from here, or that was loaded from it. */
	// declared before init: restoreState() sets it while the constructor runs
	private var syncedKey: Any? = null

	/** Whether the app is on screen; the playback position is only polled while it is. */
	protected val uiVisible = MutableStateFlow(false)

	fun onUiVisibilityChanged(visible: Boolean) {
		uiVisible.value = visible
		if (visible) {
			// the user came back (minimize, recents, dock): the server may now hold another
			// device's queue; offer or adopt it, but never while one of ours is fresh
			foreignQueueJob?.cancel()
			foreignQueueJob = viewModelScope.launch { checkForeignQueue() }
		} else {
			// going to the background, or away (the window closing): the app may be killed
			// before the debounced save
			flushState()
		}
	}

	// declared before init, like syncedKey: until restored, there's nothing to save
	private var restored = false

	/** Saves the state right away, skipping the debounce: the app may be about to go. */
	fun flushState() {
		if (restored) stateRepository.flush(uiState.value)
	}

	// declared before init, like syncedKey
	private val autoplaySongs = MutableStateFlow<List<DomainSong>>(emptyList())

	/**
	 * Autoplay: songs similar to the queue, which join it one by one as it runs out. They are
	 * never part of the queue, so they aren't saved or synced; queued songs are left out.
	 */
	val autoplay: StateFlow<List<DomainSong>> = combine(
		autoplaySongs,
		uiState.map { it.queue }.distinctUntilChanged { old, new -> old === new },
		connectivityManager.isOnline
	) { songs, queue, online ->
		if (!online) return@combine emptyList()
		val queued = queue.mapTo(HashSet()) { it.id }
		songs.filter { it.id !in queued && !isExplicit(it) }
	}.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

	init {
		observeVolumeMuted()
		observeCurrentSongDelivery()
	}

	/**
	 * Restores the saved queue and starts what depends on it. Its platform module calls it once
	 * the platform subclass is built: restoring calls [syncPlayerWithState], which reads the
	 * subclass' fields, and the constructor's thread can't tell when they're set (a test builds
	 * the player off the main thread, so a restore hopping to Main raced the constructor).
	 */
	fun start() {
		// off the calling thread, so it runs after Koin has stored this player (Nucleus' Main
		// runs inline on its own thread)
		viewModelScope.launch(Dispatchers.Default) {
			withContext(Dispatchers.Main) {
				restoreState()
				restored = true
				observeAndSaveState()
				observeAutoFill()
				observeAutoplay()
				// the server's queue vs. this device's, decided when it comes up and again on each
				// foreground: never live-polled, and never taken from a recently-active device
				checkForeignQueue()
			}
		}
	}

	/** The queue noticed in the foreground check, so an identical re-check doesn't re-offer. */
	private var lastOfferedKey: Any? = null

	/** The foreground check in flight; re-entry cancels and restarts it around a queue change. */
	private var foreignQueueJob: Job? = null

	/** Fetches the server's queue and offers (or adopts) it per [QueueSyncManager.decision]. */
	private suspend fun checkForeignQueue() {
		// the current queue stays until the user picks; a fresh device with nothing may resume
		// silently. Everything else is an offer with an Undo that puts this device's queue back.
		if (lastOfferedKey == syncedKey) return
		if (!preferenceManager.queueSyncEnabled) return
		if (!connectivityManager.isOnline.value) return
		val previous = uiState.value
		if (previous.queue.isEmpty()) return
		val remote = try {
			queueSyncManager.fetch()
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.w("MediaPlayerViewModel", "could not fetch the server queue", e)
			return
		}
		if (remote == null) return
		val decision = queueSyncManager.decision(
			remote,
			previous,
			Clock.System.now().toEpochMilliseconds()
		)
		if (decision == QueueSyncManager.Decision.Adopt) {
			replaceQueue(remote.toState(previous))
			queueSyncManager.markPickedUp(remote)
			return
		}
		if (decision != QueueSyncManager.Decision.Offer) return
		lastOfferedKey = syncedKey
		snackBarManager.notify(
			PlayerEvent(
				resource = Res.string.notice_resume_from_device,
				args = listOf(QueueSyncManager.sourceName(remote.changedBy)),
				action = Res.string.action_resume,
				onAction = {
					replaceQueue(remote.toState(uiState.value))
					queueSyncManager.markPickedUp(remote)
				},
				onDismiss = {},
				// stays up until picked or dismissed
				persistent = true,
				dismissible = true
			)
		)
	}

	protected abstract val snackBarManager: SnackBarManager

	/**
	 * Once per app run: when playback starts while the device's media volume is at 0, hint at
	 * raising it. Watching the state's edge catches notification and media-button starts too,
	 * not just the in-app play buttons. Desktop and web report 1f from [VolumeProvider], so they
	 * never fire.
	 */
	private fun observeVolumeMuted() {
		viewModelScope.launch {
			var everWarned = false
			var wasPlayingWithSong = false
			uiState
				.map { it.currentSong != null && !it.isPaused }
				.distinctUntilChanged()
				.collect { playing ->
					val risingEdge = playing && !wasPlayingWithSong
					wasPlayingWithSong = playing
					if (!risingEdge || everWarned) return@collect
					if (volumeProvider.read() > 0.01f) return@collect
					everWarned = true
					snackBarManager.notify(Res.string.notice_volume_muted)
				}
		}
	}

	private fun observeCurrentSongDelivery() {
		viewModelScope.launch {
			uiState
				.map { it.currentSong }
				.distinctUntilChanged { old, new -> old?.id == new?.id }
				.collect { song ->
					updateDeliveryDetails(song)
				}
		}
	}

	protected open fun updateDeliveryDetails(song: DomainSong?) {
		if (song == null) {
			_uiState.update { it.copy(playbackDetails = null) }
			return
		}
		viewModelScope.launch {
			val wanted = requestedQuality()
			val entry = audioStore.playable(song.id, wanted, connectivityManager.isOnline.value)
			val (source, quality, isTranscoded) = if (entry != null) {
				val q = AudioQuality.parse(entry.quality)
				Triple(
					if (entry.pinned) PlaybackSource.Download else PlaybackSource.Cache,
					q,
					q != AudioQuality.Raw
				)
			} else {
				Triple(
					PlaybackSource.Stream,
					wanted,
					wanted != AudioQuality.Raw
				)
			}
			_uiState.update { state ->
				if (state.currentSong?.id != song.id) return@update state
				val existing = state.playbackDetails?.takeIf { it.songId == song.id }
				val details = (existing ?: PlaybackDetails(songId = song.id)).copy(
					source = source,
					codec = existing?.codec ?: formatCodecName(null, quality.format ?: song.fileExtension),
					bitrateKbps = existing?.bitrateKbps ?: (quality.kbps.takeIf { it > 0 } ?: song.bitRate),
					sampleRateHz = existing?.sampleRateHz ?: song.sampleRate,
					channelCount = existing?.channelCount ?: song.audioChannelCount,
					bitDepth = existing?.bitDepth ?: song.bitDepth,
					isTranscoded = isTranscoded
				)
				state.copy(playbackDetails = details)
			}
		}
	}

	protected open fun requestedQuality(): AudioQuality {
		val isCellular = connectivityManager.isCellular.value
		val bitrate = if (preferenceManager.isAdvancedTranscodingActive) {
			if (isCellular) preferenceManager.customMaxBitrateCellular else preferenceManager.customMaxBitrateWifi
		} else {
			val q = if (isCellular) preferenceManager.streamingQualityCellular else preferenceManager.streamingQualityWifi
			q.bitrateIos
		}
		val container = if (preferenceManager.isAdvancedTranscodingActive) {
			if (isCellular) preferenceManager.customFormatCellular else preferenceManager.customFormatWifi
		} else {
			val q = if (isCellular) preferenceManager.streamingQualityCellular else preferenceManager.streamingQualityWifi
			q.containerIos
		}
		return AudioQuality.of(container, bitrate)
	}

	/** Inserts [songs] at [index] of the queue, keeping the current song playing. */
	protected abstract fun insertIntoQueue(index: Int, songs: List<DomainSong>)
	abstract fun removeFromQueue(index: Int)
	abstract fun moveQueueItem(fromIndex: Int, toIndex: Int)
	abstract fun clearQueue()
	abstract fun playAt(index: Int)
	abstract fun playRadio(radio: DomainRadio)
	abstract override fun pause()
	abstract fun resume()
	abstract fun seek(normalized: Float)

	/** Moves the playhead [offset] from where it is, staying within the song. */
	fun seekBy(offset: Duration) {
		val state = _uiState.value
		val duration = state.currentSong?.duration?.takeIf { it.isPositive() } ?: return
		seek(((duration * state.progress.toDouble() + offset) / duration).toFloat().coerceIn(0f, 1f))
	}

	abstract fun next()
	abstract fun previous()
	abstract fun toggleShuffle()
	abstract fun toggleRepeat()
	abstract fun shufflePlay(collection: DomainSongCollection)
	abstract fun setPlaybackSpeed(value: Float)

	/** 0..1, or null where volume belongs to the device (hardware keys) and the app shows none. */
	open val volume: StateFlow<Float>? = null
	open fun setVolume(value: Float) {}

	fun addToQueueSingle(song: DomainSong, notify: Boolean = true) =
		addToQueue(listOf(song), notify)

	fun addToQueue(collection: DomainSongCollection, notify: Boolean = true) =
		addToQueue(collection.orderedSongs(), notify)

	fun addToQueue(songs: List<DomainSong>, notify: Boolean = true) =
		enqueue(songs, next = false, notify = notify)

	fun playNextSingle(song: DomainSong) = enqueue(listOf(song), next = true, notify = true)

	fun playNext(collection: DomainSongCollection) =
		enqueue(collection.orderedSongs(), next = true, notify = true)

	fun playNext(songs: List<DomainSong>) = enqueue(songs, next = true, notify = true)

	private fun DomainSongCollection.orderedSongs() =
		if (this is DomainAlbum) songs.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }))
		else songs

	/**
	 * Queues [songs] right after the current song ([next]) or at the end of the queue.
	 * User actions ([notify]) move songs that are already queued instead of duplicating
	 * them, and offer an undo.
	 */
	private fun enqueue(songs: List<DomainSong>, next: Boolean, notify: Boolean) {
		@Suppress("NAME_SHADOWING")
		val songs = playable(songs)
		if (songs.isEmpty()) return
		val state = uiState.value
		if (!notify) {
			insertIntoQueue(state.queue.size, songs)
			return
		}

		addSentryBreadcrumb("player", if (next) "play_next" else "added_to_queue")
		val ids = songs.mapTo(HashSet()) { it.id }
		// the current song stays put: queuing it again adds a copy
		val moved = state.queue.withIndex()
			.filter { (index, song) -> index != state.currentIndex && song.id in ids }
		moved.asReversed().forEach { removeFromQueue(it.index) }

		val current = state.currentIndex - moved.count { it.index < state.currentIndex }
		val at = if (next) current + 1 else state.queue.size - moved.size
		insertIntoQueue(at, songs)

		val message = when {
			moved.size < songs.size -> if (next) Res.string.notice_play_next else Res.string.notice_added_to_queue
			next -> Res.string.notice_moved_play_next
			else -> Res.string.notice_moved_to_end
		}
		snackBarManager.notifyWithUndo(message) { undoEnqueue(at, songs, moved) }
	}

	private fun undoEnqueue(at: Int, songs: List<DomainSong>, moved: List<IndexedValue<DomainSong>>) {
		val queue = uiState.value.queue
		// ponytail: if the queue changed since, the undo is dropped rather than guessed
		if (at + songs.size > queue.size) return
		if (queue.subList(at, at + songs.size).map { it.id } != songs.map { it.id }) return

		for (i in songs.indices.reversed()) removeFromQueue(at + i)
		moved.forEach { (index, song) -> insertIntoQueue(index, listOf(song)) }
	}

	fun removeFromQueueWithUndo(index: Int) {
		val song = uiState.value.queue.getOrNull(index) ?: return
		addSentryBreadcrumb("player", "removed_from_queue")
		removeFromQueue(index)
		snackBarManager.notifyWithUndo(Res.string.notice_removed_from_queue) {
			insertIntoQueue(index, listOf(song))
		}
	}

	fun clearQueueWithUndo() = emptyQueueWithUndo(Res.string.notice_queue_cleared, "queue_cleared")

	/**
	 * Closes the player: stops playback and empties the queue, as clearing it does, but the
	 * server keeps the queue (the empty one is never pushed), so another device can pick it up.
	 */
	fun dismissWithUndo() =
		emptyQueueWithUndo(Res.string.notice_player_closed, "player_dismissed", keepServerQueue = true)

	private fun emptyQueueWithUndo(
		message: StringResource,
		breadcrumb: String,
		keepServerQueue: Boolean = false
	) {
		val state = uiState.value
		if (state.queue.isEmpty()) return
		addSentryBreadcrumb("player", breadcrumb)
		this.keepServerQueue = keepServerQueue
		clearQueue()
		snackBarManager.notifyWithUndo(message) {
			if (uiState.value.queue.isNotEmpty()) return@notifyWithUndo
			// as it was: song, position, and playing if it was
			val restored = state.copy(isLoading = false, isBuildingMix = false)
			_uiState.value = restored
			syncPlayerWithState(restored)
		}
	}

	/** Set by [dismissWithUndo] until a queue comes back: no empty queue reaches the server. */
	private var keepServerQueue = false

	protected fun PlayerUiState.withRemoved(index: Int): PlayerUiState {
		if (index !in queue.indices) return this
		val newQueue = queue.toMutableList().apply { removeAt(index) }
		val newIndex = when {
			index < currentIndex -> currentIndex - 1
			index == currentIndex -> if (newQueue.isEmpty()) -1 else currentIndex.coerceAtMost(newQueue.size - 1)
			else -> currentIndex
		}
		return copy(queue = newQueue, currentIndex = newIndex, currentSong = newQueue.getOrNull(newIndex))
	}

	protected fun PlayerUiState.withMoved(fromIndex: Int, toIndex: Int): PlayerUiState {
		if (fromIndex !in queue.indices || toIndex !in queue.indices) return this
		val newQueue = queue.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
		val newIndex = when (currentIndex) {
			fromIndex -> toIndex
			in (fromIndex + 1)..toIndex -> currentIndex - 1
			in toIndex until fromIndex -> currentIndex + 1
			else -> currentIndex
		}
		return copy(queue = newQueue, currentIndex = newIndex, currentSong = newQueue.getOrNull(newIndex))
	}

	protected fun PlayerUiState.withInserted(index: Int, songs: List<DomainSong>): PlayerUiState {
		val at = index.coerceIn(0, queue.size)
		return copy(
			queue = queue.take(at) + songs + queue.drop(at),
			currentIndex = when {
				currentIndex == -1 -> 0
				at <= currentIndex -> currentIndex + songs.size
				else -> currentIndex
			},
			currentSong = if (currentIndex == -1) songs.firstOrNull() else currentSong
		)
	}

	fun playNow(song: DomainSong) = playNow(listOf(song))

	fun playNow(collection: DomainSongCollection, startIndex: Int = 0) {
		playLog.recordCollection(collection)
		playNow(collection.orderedSongs(), startIndex)
	}

	fun playNow(songs: List<DomainSong>, startIndex: Int = 0) = startQueue(songs, startIndex, mix = null)

	private fun startQueue(all: List<DomainSong>, startIndex: Int, mix: InstantMix?) {
		// the queue this mix was being built for is gone with it
		mixJob?.cancel()
		// offline, songs that can't play are left out: start from the first one that can
		val songs = playable(all).ifEmpty {
			// nothing to play, and this queue won't be built either: don't wait on a mix
			if (uiState.value.isBuildingMix) abandonMix()
			return
		}
		val start = all.take(startIndex).count(::canPlay).takeIf { it < songs.size } ?: 0
		addSentryBreadcrumb(
			"player", "queue_started",
			data = mapOf("songs" to songs.size, "mix" to (mix != null))
		)
		// before clearQueue: platforms clear by copying the state, which keeps the mix
		_uiState.update { it.copy(instantMix = mix, isBuildingMix = false) }
		// the old queue's: auto-fill would otherwise pick one before the new ones arrive
		autoplaySongs.value = emptyList()
		clearQueue()
		addToQueue(songs, notify = false)
		playAt(start)
	}

	/** The queue's instant mix, while the queue holds only its songs (it may skip explicit ones). */
	val instantMix: StateFlow<InstantMix?> = uiState.map { state ->
		state.instantMix?.takeIf { mix ->
			state.queue.isNotEmpty() && state.queue.all { it.id in mix.songIds }
		}
	}.stateIn(viewModelScope, SharingStarted.Eagerly, null)

	/**
	 * Replaces the queue with songs the server finds similar to [seedId] (a song, album or
	 * artist id), with an undo. A [seed] song plays first.
	 */
	fun playInstantMix(seedId: String, seedName: String, seed: DomainSong? = null) {
		if (offline()) return
		addSentryBreadcrumb("player", "instant_mix")
		startInstantMix(seedName, seed) { songRepository.getSimilarSongs(seedId) }
	}

	/**
	 * An instant mix seeded by a few of [songs], for lists the server can't take as a seed
	 * (playlists, Quick picks).
	 */
	fun playInstantMix(songs: List<DomainSong>, name: String) {
		if (offline()) return
		addSentryBreadcrumb("player", "instant_mix")
		startInstantMix(name, null) { similarTo(songs) }
	}

	/** Songs the server finds similar to a few of [songs], interleaved. */
	private suspend fun similarTo(songs: List<DomainSong>): List<DomainSong> = coroutineScope {
		// ponytail: 3 random seeds, one call each, at once: the server takes seconds per call
		val lists = songs.distinctBy { it.id }.shuffled().take(3)
			.map { async { songRepository.getSimilarSongs(it.id, count = 20) } }.awaitAll()
		(0 until (lists.maxOfOrNull { it.size } ?: 0))
			.flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
			.distinctBy { it.id }
	}

	/** Plays [songs] as they are, as a mix called [name] (AudioMuse-AI results), with an undo. */
	fun playMix(songs: List<DomainSong>, name: String) = startInstantMix(name, null) { songs }

	/** Plays the songs [fetch] returns as a mix called [name], with an undo. */
	fun playMix(name: String, fetch: suspend () -> List<DomainSong>) {
		if (!offline()) startInstantMix(name, null, fetch)
	}

	/** True, with a snackbar saying so, when offline: for what needs the server. */
	private fun offline(): Boolean {
		if (connectivityManager.isOnline.value) return false
		snackBarManager.notify(Res.string.info_not_available_offline)
		return true
	}

	/** The mix being built; starting another one, or a queue, abandons it. */
	private var mixJob: Job? = null

	/** Identifies the mix being built, so a slower earlier one can't apply over a newer. */
	private var mixCount = 0

	private fun startInstantMix(
		seedName: String,
		seed: DomainSong?,
		fetchSimilar: suspend () -> List<DomainSong>
	) {
		// what an undo goes back to: the queue as it was before the tap
		val previous = uiState.value
		val building = ++mixCount
		// the seed is known: it plays while the server looks for the rest (which joins it)
		if (seed != null) startQueue(listOf(seed), 0, InstantMix(seedName, setOf(seed.id)))
		_uiState.update { it.copy(isBuildingMix = true) }
		// said now rather than a second later, when the mix is already playing: the undo is how
		// a tap that wasn't meant to replace the queue is taken back, so it has to be offered then
		snackBarManager.notifyWithUndo(Res.string.notice_instant_mix, seedName) {
			replaceQueue(previous)
		}
		mixJob = viewModelScope.launch {
			val similar = try {
				fetchSimilar()
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				Logger.w("MediaPlayerViewModel", "could not fetch similar songs", e)
				snackBarManager.notify(Res.string.notice_server_unreachable)
				abandonMix()
				return@launch
			}
			// a newer mix, or a queue started meanwhile, owns the player now
			if (building != mixCount) return@launch
			if (similar.isEmpty()) {
				snackBarManager.notify(Res.string.notice_no_similar_songs)
				abandonMix()
				return@launch
			}
			if (uiState.value.currentSong?.id != (seed?.id ?: previous.currentSong?.id)) {
				abandonMix()
				return@launch
			}
			val songs = listOfNotNull(seed) + similar.filter { it.id != seed?.id }
			if (seed == null) startQueue(songs, 0, InstantMix(seedName, songs.mapTo(HashSet()) { it.id }))
			else {
				// the seed's already playing: the rest of the mix follows it, without a restart
				_uiState.update { it.copy(instantMix = InstantMix(seedName, songs.mapTo(HashSet()) { it.id })) }
				insertIntoQueue(1, songs.drop(1))
			}
			_uiState.update { it.copy(isBuildingMix = false) }
		}
	}

	/** The mix couldn't be built: stop the spinner, and stop calling the queue one. */
	private fun abandonMix() {
		_uiState.update { it.copy(isBuildingMix = false, instantMix = null) }
	}

	// ponytail: probed once per run; a server switch in Settings keeps the old answer
	private var canMix: Boolean? = null

	/**
	 * Whether the server finds similar songs at all. The API can't tell, so this asks about a
	 * few random songs: servers without similarity answer with nothing or an error.
	 */
	suspend fun canMix(): Boolean {
		canMix?.let { return it }
		if (!connectivityManager.isOnline.value) return false
		// an empty library is still syncing: ask again later
		val seeds = songRepository.getRandomSongs(3).ifEmpty { return false }
		return try {
			seeds.any { songRepository.getSimilarSongs(it.id, count = 1).isNotEmpty() }
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.w("MediaPlayerViewModel", "could not probe for similar songs", e)
			false
		}.also { canMix = it }
	}

	fun togglePlay() {
		addSentryBreadcrumb("player", "toggle_play", data = mapOf("paused" to uiState.value.isPaused))
		if (!uiState.value.isPaused) {
			pause()
		} else {
			resume()
		}
	}

	abstract fun syncPlayerWithState(state: PlayerUiState)

	private var autoFillJob: Job? = null

	/** Whether the server can find paths between songs, for [playSonicPathTo]. */
	suspend fun canFindSonicPaths() = "sonicSimilarity" in queueSyncManager.extensions()

	/**
	 * Replaces what comes after the current song with songs that ease from it into [target],
	 * ending on [target], with an undo.
	 */
	fun playSonicPathTo(target: DomainSong) {
		val current = uiState.value.currentSong ?: return
		if (offline()) return
		viewModelScope.launch {
			val path = try {
				songRepository.getSonicPath(current.id, target.id)
			} catch (e: Exception) {
				if (e is CancellationException) throw e
				Logger.w("MediaPlayerViewModel", "could not find a sonic path", e)
				snackBarManager.notify(Res.string.notice_server_unreachable)
				return@launch
			}
			// the server may or may not include the ends
			val songs = path.filter { it.id != current.id && it.id != target.id } + target
			val previous = uiState.value
			val start = previous.currentIndex + 1
			for (index in previous.queue.lastIndex downTo start) removeFromQueue(index)
			insertIntoQueue(start, songs)
			snackBarManager.notifyWithUndo(Res.string.notice_sonic_path, target.title) {
				replaceQueue(previous)
			}
		}
	}

	/** Checks for auto-fill whenever the songs left or the last song change. */
	@OptIn(FlowPreview::class)
	private fun observeAutoFill() {
		// driven by the state, not by callers: platforms update the queue asynchronously, so a
		// check right after a change still sees the old queue; the debounce lets a queue swap
		// settle, since the player briefly reports the old queue's index against the new songs
		viewModelScope.launch {
			uiState
				.map { (it.queue.size - it.currentIndex) to it.queue.lastOrNull()?.id }
				.distinctUntilChanged()
				.debounce(500.milliseconds)
				.collect { checkAndAutoFillQueue() }
		}
	}

	/** When one song is left, queues the first [autoplay] song, or a random one without any. */
	private fun checkAndAutoFillQueue() {
		// the state can change while the server answers
		if (!preferenceManager.autoFillQueue || autoFillJob?.isActive == true) return
		// a mix being built is a one-song queue only until its songs arrive: not a queue running out
		if (uiState.value.isBuildingMix) return

		val state = uiState.value
		if (state.currentIndex !in state.queue.indices || state.queue.size - state.currentIndex > 1) return

		autoFillJob = viewModelScope.launch {
			// a queue that just started may still be waiting for its suggestions
			val song = withTimeoutOrNull(AUTOPLAY_WAIT) { autoplay.first { it.isNotEmpty() } }
				?.first()
				?: songRepository.getRandomSongs(1).firstOrNull()
				?: return@launch
			addToQueue(listOf(song), notify = false)
		}
	}

	/** Fetches [autoplay] songs when the queue gains songs that didn't come from it. */
	@OptIn(FlowPreview::class)
	private fun observeAutoplay() {
		var seeded = emptySet<String>()
		viewModelScope.launch {
			combine(
				snapshotFlow { preferenceManager.autoFillQueue },
				connectivityManager.isOnline,
				uiState.map { it.queue }.distinctUntilChanged { old, new -> old === new }
			) { enabled, online, queue -> queue.takeIf { enabled && online } }
				.debounce(500.milliseconds)
				.collectLatest { queue ->
					if (queue == null) return@collectLatest
					// the mix being built fetches these songs itself: wait for it rather than
					// asking the server for the same suggestions twice, for a queue a second old
					if (uiState.value.isBuildingMix) return@collectLatest
					val ids = queue.mapTo(HashSet()) { it.id }
					val added = ids - seeded
					seeded = ids
					// joining from Autoplay, removals and reorders keep the list until it runs low
					val fromAutoplay = autoplaySongs.value.mapTo(HashSet()) { it.id }
					if (autoplay.value.size >= AUTOPLAY_LOW && fromAutoplay.containsAll(added)) {
						return@collectLatest
					}
					autoplaySongs.value = if (queue.isEmpty()) emptyList() else try {
						similarTo(queue)
					} catch (e: Exception) {
						if (e is CancellationException) throw e
						Logger.w("MediaPlayerViewModel", "could not fetch songs for autoplay", e)
						return@collectLatest
					}
				}
		}
	}

	/** Plays the [autoplay] [song], queuing it and the ones before it. */
	fun playAutoplay(song: DomainSong) {
		val all = autoplay.value
		val songs = playable(all.take(all.indexOf(song) + 1)).ifEmpty { return }
		val at = uiState.value.queue.size
		addSentryBreadcrumb("player", "autoplay", data = mapOf("songs" to songs.size))
		insertIntoQueue(at, songs)
		playAt(at + songs.lastIndex)
	}

	/** Moves the [autoplay] [song] into the queue at [index]. */
	fun queueAutoplay(song: DomainSong, index: Int) = insertIntoQueue(index, listOf(song))

	/** Moves the [autoplay] [song] to where [target] is. */
	fun moveAutoplay(song: DomainSong, target: DomainSong) {
		val songs = autoplay.value.toMutableList()
		val to = songs.indexOf(target)
		if (to == -1 || !songs.remove(song)) return
		songs.add(to, song)
		autoplaySongs.value = songs
	}

	fun removeFromAutoplay(song: DomainSong) =
		autoplaySongs.update { songs -> songs.filter { it.id != song.id } }

	/** The sync the device last kept: the server queue it adopted, or its own first sync. */
	private var adoptedKey: Any? = null
	private suspend fun restoreState() {
		val savedState = queueSyncManager.startupState(stateRepository.load())
			?.copy(isPaused = true, isLoading = false)
		// what was loaded is what the server has, or nothing worth pushing yet
		syncedKey = (savedState ?: _uiState.value).syncKey()
		if (savedState != null) {
			_uiState.value = savedState
			syncPlayerWithState(savedState)
		}
	}

	/** Sends this queue to the server, for the user's other devices. */
	fun sendQueueToServer() {
		viewModelScope.launch {
			snackBarManager.notify(
				if (pushQueue()) Res.string.notice_queue_sent else Res.string.notice_server_unreachable
			)
		}
	}

	/** Replaces this queue with the one on the server, with an undo. */
	fun loadQueueFromServer() {
		viewModelScope.launch {
			val remote = try {
				queueSyncManager.fetch()
			} catch (e: Exception) {
				Logger.w("MediaPlayerViewModel", "could not fetch the server queue", e)
				snackBarManager.notify(Res.string.notice_server_unreachable)
				return@launch
			}
			if (remote == null) {
				snackBarManager.notify(Res.string.notice_no_server_queue)
				return@launch
			}
			val previous = uiState.value
			replaceQueue(remote.toState(previous))
			queueSyncManager.markPickedUp(remote)
			snackBarManager.notifyWithUndo(
				Res.string.notice_queue_loaded,
				QueueSyncManager.sourceName(remote.changedBy)
			) { replaceQueue(previous) }
		}
	}

	/** Swaps in [state], paused, the same way the saved queue is restored at startup. */
	private fun replaceQueue(state: PlayerUiState) {
		// this queue replaces the mix being built, if any
		mixJob?.cancel()
		val paused = state.copy(isPaused = true, isLoading = false, isBuildingMix = false)
		clearQueue()
		autoplaySongs.value = emptyList()
		// a queue that came from the server, or was there before, isn't pushed back
		adoptedKey = paused.syncKey()
		syncedKey = paused.syncKey()
		_uiState.value = paused
		syncPlayerWithState(paused)
	}

	/** What a push to the server tracks: the playback status, the track and the queue. */
	private data class SyncKey(
		val songId: String?,
		val index: Int,
		val isPaused: Boolean,
		val queue: List<DomainSong>
	)

	private fun PlayerUiState.syncKey() = SyncKey(currentSong?.id, currentIndex, isPaused, queue)

	/** Saves the queue to the server; true if it got there. */
	protected suspend fun pushQueue(): Boolean {
		val state = uiState.value
		return try {
			queueSyncManager.save(state)
			syncedKey = state.syncKey()
			true
		} catch (e: Exception) {
			Logger.w("MediaPlayerViewModel", "could not save the queue to the server", e)
			false
		}
	}

	@OptIn(FlowPreview::class)
	private fun observeAndSaveState() {
		// the server gets the queue when playback starts, pauses or stops, the track changes or
		// the queue is edited, with the position at that moment; no timer, so the radio sleeps.
		// The debounce coalesces skips and edits in a row into one request
		viewModelScope.launch {
			uiState
				.distinctUntilChanged { old, new ->
					// identity for the queue, as below: progress ticks share the list
					old.currentSong?.id == new.currentSong?.id &&
						old.currentIndex == new.currentIndex &&
						old.isPaused == new.isPaused &&
						old.queue === new.queue
				}
				.debounce(QUEUE_PUSH_DEBOUNCE)
				.collect { state ->
					// a closed player leaves the server its queue, for other devices to pick up
					if (state.queue.isEmpty() && keepServerQueue) return@collect
					keepServerQueue = false
					// the right moment to push: the change is real, and this device owns it (it
					// either made the change or took the server queue over); a fresh device on
					// first interaction never pushes until it accepts what the server had
					if (preferenceManager.queueSyncEnabled && state.syncKey() != syncedKey &&
						adoptedKey != state.syncKey()
					) pushQueue()
				}
		}

		// saved off the main thread, a second after the last change: writing a long queue takes
		// a while. A save skipped by the app going away is flushState()'s; each state is stamped
		// as it's taken, so a save still in flight never overwrites a later flush.
		// ponytail: a flush landing between the flow reading a state and stamping it (a few
		// instructions) can still lose to it; the next save puts the newest state back
		val stamped = uiState.map { it to stateRepository.stamp() }
		viewModelScope.launch(Dispatchers.Default) {
			merge(
				stamped
					.distinctUntilChanged { (old), (new) ->
						// every queue mutation produces a new list (immutable songs),
						// so identity is enough: deep-comparing queues on each 200 ms
						// progress tick (which shares the list reference) is pure
						// waste on long playlists
						old.currentIndex == new.currentIndex &&
							old.queue === new.queue &&
							old.isPaused == new.isPaused &&
							old.repeatMode == new.repeatMode &&
							old.isShuffleEnabled == new.isShuffleEnabled
					}
					.debounce(SAVE_DEBOUNCE),
				// the rest (the position, seeking while paused) once it settles
				stamped.debounce(2.seconds),
			)
				.distinctUntilChanged { old, new -> old.first == new.first }
				.collect { (state, stamp) -> stateRepository.save(state, stamp) }
		}
	}

	private companion object {
		val QUEUE_PUSH_DEBOUNCE = 5.seconds
		val SAVE_DEBOUNCE = 1.seconds
		val AUTOPLAY_WAIT = 10.seconds

		/** Fewer [autoplay] songs than this and it fetches more. */
		const val AUTOPLAY_LOW = 5
	}
}

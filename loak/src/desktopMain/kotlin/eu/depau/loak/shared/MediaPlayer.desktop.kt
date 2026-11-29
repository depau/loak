package eu.depau.loak.shared

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import eu.depau.loak.domain.manager.AudioFetcher
import eu.depau.loak.domain.manager.AudioGainManager
import eu.depau.loak.domain.manager.AudioStore
import eu.depau.loak.domain.manager.ConnectivityManager
import eu.depau.loak.domain.manager.DownloadManager
import eu.depau.loak.domain.manager.MediaControlManager
import dev.nucleusframework.media.control.MediaControlEvent
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.QueueSyncManager
import eu.depau.loak.domain.manager.ScrobbleManager
import eu.depau.loak.domain.manager.ScrobblePlayerSource
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.domain.manager.SyncManager
import eu.depau.loak.domain.manager.audioExtension
import eu.depau.loak.data.database.entities.AudioFileEntity
import eu.depau.loak.domain.models.AudioQuality
import eu.depau.loak.domain.models.PlaybackDetails
import eu.depau.loak.domain.models.PlaybackSource
import eu.depau.loak.domain.models.formatCodecName
import eu.depau.loak.domain.models.formatSampleRate
import eu.depau.loak.domain.models.DomainExplicitStatus
import eu.depau.loak.domain.models.DomainRadio
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.domain.models.DomainSongCollection
import eu.depau.loak.domain.models.settings.ReplayGainMode
import eu.depau.loak.domain.repositories.PlayerStateRepository
import eu.depau.loak.domain.repositories.SongRepository
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.notice_stream_failed
import eu.depau.loak.ui.core.PlayerUiState
import eu.depau.loak.util.Logger
import eu.depau.loak.util.decibelsToLinear
import eu.depau.loak.util.effectiveGain
import dev.nucleusframework.rodio.PlaybackCallback
import dev.nucleusframework.rodio.PlaybackEvent
import org.koin.core.component.inject

/** Original-file extensions nucleus' rodio build decodes (Symphonia flac/mp3/aac/vorbis/ogg/wav). */
private val RODIO_FORMATS = setOf("flac", "mp3", "aac", "ogg", "oga", "wav")

/**
 * Desktop (JVM) implementation of [MediaPlayerViewModel], using Nucleus' rodio backend
 * (Rust rodio → Symphonia decoders: FLAC, AAC, Vorbis, MP3, WAV).
 *
 * rodio's HTTP path (playUrl) can't seek, and a FLAC file that isn't complete won't decode from
 * mid-stream, so lossless playback goes through the [AudioStore]: the Raw file is fetched to disk
 * (AudioFetcher), then played via playFile — the only fully-seekable path. To keep instant start
 * the lossy (MP3) stream begins immediately and hot-swaps to the lossless file once it's ready.
 * Everything else (lossy streams, live radio) plays straight over HTTP, native to the decoders.
 */
class DesktopMediaPlayerViewModel(
	stateRepository: PlayerStateRepository,
	songRepository: SongRepository,
	connectivityManager: ConnectivityManager,
	downloadManager: DownloadManager,
	preferenceManager: PreferenceManager,
	queueSyncManager: QueueSyncManager,
	private val syncManager: SyncManager,
	private val sessionManager: SessionManager,
	private val mediaControlManager: MediaControlManager,
	override val snackBarManager: SnackBarManager
) : MediaPlayerViewModel(
	stateRepository = stateRepository,
	songRepository = songRepository,
	connectivityManager = connectivityManager,
	downloadManager = downloadManager,
	preferenceManager = preferenceManager,
	queueSyncManager = queueSyncManager
) {

	private val audioFetcher: AudioFetcher by inject()
	private val audioGainManager: AudioGainManager by inject()

	private val rodio = AudioOutput(object : PlaybackCallback {
		override fun onEvent(event: PlaybackEvent) {}
		override fun onMetadata(key: String, value: String) {}
		override fun onError(message: String) {
			Logger.e("DesktopMediaPlayerViewModel", "rodio error: $message")
		}
	})

	/** A lossy fallback likely still streaming; cancelled before a new source takes over. */
	private var swappedAwayJob: Job? = null

	private var isTransitioningBetweenTracks = false
	private var progressJob: Job? = null
	private var lastTrackEndTime = 0L
	private var rapidEndCount = 0

	/** A source failed to start; suppress auto-advance (the progress loop must not skip the
	 *  broken track). Cleared when a new track is attempted or a source actually starts. */
	private var streamFailed = false

	/** Watches the progress loop's position samples for an output that stopped consuming them. */
	private val stallDetector = OutputStallDetector()

	/** The engine's last reported position, for the scrobble source to read without touching it. */
	@Volatile
	private var lastPositionMs = 0L

	private val scrobbleManager = ScrobbleManager(
		playerSource = object : ScrobblePlayerSource {
			// Read the player's own state, never the engine: ScrobbleManager ticks on the
			// main dispatcher, and a native read that parks there freezes the whole window.
			override val currentPosition: Long get() = lastPositionMs
			override val duration: Long
				get() = _uiState.value.currentSong?.duration?.inWholeMilliseconds ?: 0L
			override val isPlaying: Boolean
				get() = _uiState.value.currentSong != null && !_uiState.value.isPaused
		},
		connectivityManager = connectivityManager,
		syncManager = syncManager,
		sessionManager = sessionManager,
		scope = viewModelScope,
		preferenceManager = preferenceManager
	)

	override val volume = MutableStateFlow(preferenceManager.playerVolume)

	init {
		progressJob = viewModelScope.launch(Dispatchers.IO) {
			while (true) {
				delay(250)
				val positionMs = rodio.getPositionMs()
				// unanswered reads mean a call is parked in the engine; assume the source is
				// still there (the stall watchdog owns deciding the output is gone)
				val isEmpty = rodio.isEmpty() ?: false
				val isPaused = rodio.isPaused() ?: false
				positionMs?.let { ms ->
					lastPositionMs = ms
					_uiState.update { state ->
						state.copy(progress = progress(ms))
					}
				}
				when {
					isEmpty && !isTransitioningBetweenTracks && !streamFailed && !isPaused ->
						onTrackEnded()
					// a source that should be playing but isn't moving: see OutputStallDetector
					isPaused || isEmpty || isTransitioningBetweenTracks || streamFailed -> Unit
					else -> when (stallDetector.onTick(positionMs)) {
						OutputStallDetector.Action.Rebuild -> rebuildOutput()
						OutputStallDetector.Action.GiveUp -> giveUpOnOutput()
						OutputStallDetector.Action.None -> Unit
					}
				}
			}
		}

		// OS media controls (MPRIS / SMTC / Now Playing): media keys, shell widgets, headsets
		mediaControlManager.start(uiState, volume, ::onMediaControlEvent)

		// ReplayGain: when settings change (SoundScreen sliders/segmented control) the manager
		// tells us to recompute the effective volume and reapply it to rodio.
		audioGainManager.setOnGainChanged { viewModelScope.launch { applyVolume() } }
	}

	/** rodio's Sink gain: the user volume folded with the ReplayGain multiplier. */
	private fun replayGainMultiplier(): Float {
		val song = _uiState.value.currentSong
		val mode = when (val m = preferenceManager.replayGainMode) {
			// Dynamic picks Album gain when the whole queue is one album, else Track (matches Android)
			ReplayGainMode.Dynamic ->
				if (_uiState.value.queue.all { it.albumId == song?.albumId }) ReplayGainMode.Album else ReplayGainMode.Track
			else -> m
		}
		if (mode == ReplayGainMode.Off) {
			return preferenceManager.ampGain.decibelsToLinear()
		}
		val gainDb = song?.replayGain?.effectiveGain(mode)?.let { it + preferenceManager.rgAmpGain }
			?: preferenceManager.ampGain
		return gainDb.decibelsToLinear()
	}

	private suspend fun applyVolume() {
		rodio.setVolume(volume.value * replayGainMultiplier())
	}

	private fun onMediaControlEvent(event: MediaControlEvent) {
		val state = _uiState.value
		val durationMs = state.currentSong?.duration?.inWholeMilliseconds ?: 0L
		when (event) {
			MediaControlEvent.Play -> if (state.currentSong != null) resume()
			MediaControlEvent.Pause, MediaControlEvent.Stop -> pause()
			MediaControlEvent.Toggle -> if (state.currentSong != null) togglePlay()
			MediaControlEvent.Next -> next()
			MediaControlEvent.Previous -> previous()
			is MediaControlEvent.SeekBy -> if (durationMs > 0) {
				seek(((state.progress * durationMs + event.offsetMs) / durationMs).coerceIn(0f, 1f))
			}
			is MediaControlEvent.SetPosition -> if (durationMs > 0) {
				seek((event.positionMs.toFloat() / durationMs).coerceIn(0f, 1f))
			}
			is MediaControlEvent.SetVolume -> setVolume(event.volume.toFloat())
			// the window and app lifecycle aren't the player's to raise or quit
			MediaControlEvent.Raise, MediaControlEvent.Quit, is MediaControlEvent.OpenUri -> Unit
		}
	}

	override fun onCleared() {
		super.onCleared()
		rodio.close()
		progressJob?.cancel()
		swappedAwayJob?.cancel()
		mediaControlManager.stop()
	}

	// --- stream URL / quality ---

	private fun maxBitrate(): Int {
		val isCellular = connectivityManager.isCellular.value
		return if (preferenceManager.isAdvancedTranscodingActive) {
			(if (isCellular) preferenceManager.customMaxBitrateCellular else preferenceManager.customMaxBitrateWifi)
				?.takeIf { it > 0 } ?: 320
		} else {
			preferenceManager.streamingQualityCellular.takeIf { isCellular }?.bitrateIos
				?.takeIf { it > 0 } ?: preferenceManager.streamingQualityWifi.bitrateIos.takeIf { it > 0 } ?: 320
		}
	}

	private fun currentContainer(): String {
		val isCellular = connectivityManager.isCellular.value
		return if (preferenceManager.isAdvancedTranscodingActive) {
			(if (isCellular) preferenceManager.customFormatCellular else preferenceManager.customFormatWifi)
				.orEmpty().ifBlank { "mp3" }
		} else {
			"mp3"
		}
	}

	/** The stream URL for [song]'s lossy fallback (mp3 unless the user picked a format).
	 *  estimateContentLength=false: with it true, Navidrome may send a mismatched Content-Length
	 *  for transcoded streams and rodio's strict reader errors out
	 *  ("end of file before message length reached") — DownloadManager hits the same issue
	 *  and explicitly disables it.
	 *  [startPosMs] asks the server to start the stream there: rodio can't seek a remote stream
	 *  (its HTTP source reports itself unseekable), so this is the only way to resume a streamed
	 *  song mid-way. A server that doesn't know the parameter streams it from the beginning. */
	private fun streamSource(song: DomainSong, startPosMs: Long = 0L): String =
		sessionManager.api.getStreamUrl(
			id = song.id,
			maxBitRate = maxBitrate(),
			format = currentContainer(),
			timeOffset = (startPosMs / 1000).toInt().takeIf { it > 0 },
			estimateContentLength = false
		)

	/** The original-file URL for lossless playback (Raw): no transcode, no bitrate cap. */
	private fun losslessStreamUrl(song: DomainSong): String =
		sessionManager.api.getStreamUrl(
			id = song.id,
			maxBitRate = 0,
			format = null
		) + "&estimateContentLength=true"

	/** Whether [song] should be played losslessly (Raw): the user chose lossless (bitrate 0, no
	 *  container) or an advanced "raw"/"flac" container. Radio is never lossless, nor is an
	 *  original rodio can't decode (APE, WavPack, Opus, ALAC…): that one plays transcoded. */
	private fun wantsLossless(song: DomainSong): Boolean {
		if (song.id.startsWith("radio_")) return false
		if (song.fileExtension?.lowercase() !in RODIO_FORMATS) return false
		val q = qualityRequested()
		return q.format == null || q.format.equals("flac", true)
	}

	private fun qualityRequested(): AudioQuality {
		val isCellular = connectivityManager.isCellular.value
		return if (preferenceManager.isAdvancedTranscodingActive) {
			AudioQuality.of(currentContainer(), maxBitrate())
		} else {
			val q = if (isCellular) preferenceManager.streamingQualityCellular else preferenceManager.streamingQualityWifi
			AudioQuality.of(q.containerIos, q.bitrateIos)
		}
	}

	override fun requestedQuality(): AudioQuality = qualityRequested()

	// the shared guess from the store can't know about the mp3 fallback or the hot-swap:
	// setDecoderInfo reports what rodio actually plays once a source starts
	override fun updateDeliveryDetails(song: DomainSong?) {
		if (song == null) super.updateDeliveryDetails(null)
	}

	// a stored original rodio can't decode (a download kept as is) streams transcoded instead
	private suspend fun storedFile(song: DomainSong): AudioFileEntity? =
		audioStore.bestComplete(song.id)
			?.takeIf { it.fileName.substringAfterLast('.').lowercase() in RODIO_FORMATS }

	/** Reports what rodio decodes: the store [file], or the HTTP stream when null. */
	private fun setDecoderInfo(song: DomainSong, file: AudioFileEntity?) {
		val quality = file?.let { AudioQuality.parse(it.quality) }
			?: AudioQuality.of(currentContainer(), maxBitrate())
		val raw = quality == AudioQuality.Raw
		val stereo = song.audioChannelCount != 1
		val details = PlaybackDetails(
			songId = song.id,
			source = when {
				file == null -> PlaybackSource.Stream
				file.pinned -> PlaybackSource.Download
				else -> PlaybackSource.Cache
			},
			codec = formatCodecName(
				null,
				file?.fileName?.substringAfterLast('.') ?: quality.format ?: song.fileExtension
			),
			bitrateKbps = quality.kbps.takeIf { it > 0 } ?: song.bitRate,
			sampleRateHz = song.sampleRate,
			channelCount = song.audioChannelCount,
			bitDepth = song.bitDepth.takeIf { raw },
			isTranscoded = !raw,
			decoder = "rodio (Symphonia)",
			pcmFormat = "PCM",
			outputFormat = formatSampleRate(song.sampleRate ?: 44_100) +
				if (stereo) " · Stereo" else " · Mono",
			outputDevice = "Default audio device"
		)
		_uiState.update { state ->
			if (state.currentSong?.id != song.id) state else state.copy(playbackDetails = details)
		}
	}

	// --- playback ---

	override fun playAt(index: Int) = playAt(index, startPosMs = 0L)

	/**
	 * Starts the queue entry at [index], [startPosMs] into the song. A normal start begins at the
	 * beginning; a rebuilt output (see [rebuildOutput]) resumes where the old one stopped, so a
	 * stalled output costs the listener a moment instead of their place in the song.
	 */
	private fun playAt(index: Int, startPosMs: Long) {
		if (isTransitioningBetweenTracks) return
		val songToPlay = _uiState.value.queue.getOrNull(index) ?: return

		// Held until the source actually starts (see transferTo): rodio.playUrl can block for
		// seconds inside the IO coroutine, and clearing the flag here would let the progress
		// loop see the still-empty previous source as "ended" and skip the new track.
		val startToken = ++sourceStartToken
		isTransitioningBetweenTracks = true
		streamFailed = false
		stallDetector.reset()
		// the engine has no position yet: this is what the scrobbler and a resume read until
		// the first tick of the new source
		lastPositionMs = startPosMs
		_uiState.update {
			it.copy(
				currentIndex = index,
				currentSong = songToPlay,
				isPaused = false,
				isLoading = false,
				progress = progress(startPosMs, songToPlay)
			)
		}
		scrobbleManager.onMediaChanged(songToPlay.id)
		transferTo(songToPlay, startToken, startPosMs)
	}

	/** Monotonic token identifying the current source-start. The end-detection flag is only
	 *  cleared by the start that owns it, so a cancelled (superseded) start's completion can't
	 *  stomp the flag of the start that replaced it and re-expose the skip race. */
	private var sourceStartToken = 0

	/** Plays [song]: a complete store file if present; else for lossless it starts the mp3
	 *  fallback now and hot-swaps to the original file once fetched; else it streams in the
	 *  selected container.
	 *  [isTransitioningBetweenTracks] stays true until rodio has actually been handed a source
	 *  (for lossless: until the hot-swap starts), so the end-detection loop can't skip the new
	 *  track while its stream is still connecting. */
	private fun transferTo(song: DomainSong, startToken: Int, startPosMs: Long) {
		viewModelScope.launch(Dispatchers.IO) {
			val myToken = startToken
			// set by the swap job when it takes over starting the FLAC source; if it is, the
			// finally here must NOT clear the flag (the swap job clears it instead).
			var swapOwnsFlag = false
			try {
				swappedAwayJob?.cancel()
				swappedAwayJob = null
				val stored = storedFile(song)
				if (stored != null) {
					playFileSource(song, stored, startPosMs)
					return@launch
				}
				if (!wantsLossless(song)) {
					playStreamingFallback(song, startPosMs)
					return@launch
				}
				// lossless wanted but no file yet: start mp3 now, fetch Raw, swap on ready.
				// if the mp3 fallback can't start, there's no point spooling: abort and keep
				// the (correctly paused) error state — never swap into a broken half-state.
				if (!playStreamingFallback(song, startPosMs)) return@launch
				val fetch = audioFetcher.fetch(
					songId = song.id,
					quality = AudioQuality.Raw,
					extension = audioExtension(AudioQuality.Raw, song.fileExtension),
					download = false,
					url = { losslessStreamUrl(song) }
				) ?: return@launch
				val result = fetch.progress.first { it.done || it.failed }
				if (!result.done) {
					// the mp3 fallback is playing fine; leave it. Log for diagnostics.
					Logger.w("DesktopMediaPlayerViewModel", "lossless fetch of ${song.id} failed; keeping mp3 fallback")
					return@launch
				}
				if (_uiState.value.currentSong?.id != song.id) return@launch
				val done = audioStore.bestComplete(song.id)
					?: run { Logger.w("DesktopMediaPlayerViewModel", "lossless file for ${song.id} vanished"); return@launch }
				// mp3 was playing; swap to the original file at the same position.
				// playFileSource resets isPaused=false, so the button stays correct even if the
				// fallback had briefly reported a failure.
				val positionMs = rodio.getPositionMs()?.coerceAtLeast(0L) ?: 0L
				val wasPaused = rodio.isPaused() ?: false
				swapOwnsFlag = true
				swappedAwayJob = viewModelScope.launch(Dispatchers.IO) {
					try {
						if (sourceStartToken != myToken) return@launch
						if (!playFileSource(song, done, startPosMs = positionMs)) return@launch
						if (wasPaused) pause()
					} finally {
						if (sourceStartToken == myToken) isTransitioningBetweenTracks = false
					}
				}
			} finally {
				if (!swapOwnsFlag && sourceStartToken == myToken) isTransitioningBetweenTracks = false
			}
		}
	}

	/** Starts the lossy HTTP stream for [song], from [startPosMs] into it. Returns true if the
	 *  stream was accepted by rodio. On failure the UI is paused, the error is logged and toasted,
	 *  and [streamFailed] is set so the progress loop doesn't auto-skip the broken track. */
	private suspend fun playStreamingFallback(song: DomainSong, startPosMs: Long = 0L): Boolean {
		try {
			rodio.playUrl(streamSource(song, startPosMs), loop = false, startAtMs = startPosMs)
			applyVolume()
			streamFailed = false
			_uiState.update { it.copy(isPaused = false, isLoading = false) }
			setDecoderInfo(song, file = null)
			scrobbleManager.onPlayStateChanged(true)
			return true
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.e("DesktopMediaPlayerViewModel", "Failed to stream ${song.id}", e)
			streamFailed = true
			_uiState.update { it.copy(isPaused = true, isLoading = false) }
			snackBarManager.notify(Res.string.notice_stream_failed, streamFailureReason(e))
			return false
		}
	}

	/** Plays a complete store [file]. Returns true if playback started. */
	private suspend fun playFileSource(song: DomainSong, file: AudioFileEntity, startPosMs: Long = 0L): Boolean {
		val path = audioStore.pathOf(file)
		try {
			rodio.playFile(path, loop = false)
			if (startPosMs > 0) runCatching { rodio.seekToMs(startPosMs) }
			applyVolume()
			streamFailed = false
			_uiState.update { it.copy(isPaused = false, isLoading = false) }
			setDecoderInfo(song, file)
			scrobbleManager.onPlayStateChanged(true)
			return true
		} catch (e: Exception) {
			if (e is CancellationException) throw e
			Logger.e("DesktopMediaPlayerViewModel", "Failed to play file $path", e)
			streamFailed = true
			_uiState.update { it.copy(isPaused = true, isLoading = false) }
			snackBarManager.notify(Res.string.notice_stream_failed, streamFailureReason(e))
			return false
		}
	}

	/** Human-readable short reason for a stream failure, for the error toast. */
	private fun streamFailureReason(e: Exception): String {
		val msg = e.message ?: return "unknown error"
		return msg
			.removePrefix("http error: ")
			.lineSequence().first()
			.take(90)
	}

	override fun playRadio(radio: DomainRadio) {
		val radioId = "radio_${radio.name.hashCode()}"
		val dummyRadioSong = DomainSong(
			id = radioId,
			title = radio.name,
			artistName = "Live Radio",
			albumId = "radio_album",
			albumTitle = "Live Stream",
			duration = kotlin.time.Duration.ZERO,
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
			fileExtension = null,
			mimeType = null,
			filePath = radio.streamUrl,
			starredAt = null,
			musicBrainzId = null,
			explicitStatus = DomainExplicitStatus.Unknown,
			artists = emptyList(),
			albumArtists = emptyList(),
			isExternal = false
		)

		stallDetector.reset()
		_uiState.update { state ->
			state.copy(
				queue = listOf(dummyRadioSong),
				currentIndex = 0,
				currentSong = dummyRadioSong,
				isLoading = false,
				isPaused = false
			)
		}
		viewModelScope.launch { startRadioStream(radio.streamUrl, radioId) }
	}

	/** Starts [url] as the live radio stream for [radioId]. A live stream has no position to
	 *  resume, so this is also the whole recovery for a radio whose output died. */
	private suspend fun startRadioStream(url: String, radioId: String) {
		try {
			rodio.playRadio(url)
			applyVolume()
			streamFailed = false
			scrobbleManager.onMediaChanged(radioId)
			scrobbleManager.onPlayStateChanged(true)
		} catch (e: Exception) {
			Logger.e("DesktopMediaPlayerViewModel", "Failed to start radio stream", e)
			streamFailed = true
			_uiState.update { it.copy(isPaused = true, isLoading = false) }
			snackBarManager.notify(Res.string.notice_stream_failed, streamFailureReason(e))
		}
	}

	override fun insertIntoQueue(index: Int, songs: List<DomainSong>) {
		_uiState.update { it.withInserted(index, songs) }
	}

	override fun removeFromQueue(index: Int) {
		_uiState.update { it.withRemoved(index) }
	}

	override fun moveQueueItem(fromIndex: Int, toIndex: Int) {
		_uiState.update { it.withMoved(fromIndex, toIndex) }
	}

	override fun clearQueue() {
		swappedAwayJob?.cancel()
		swappedAwayJob = null
		// supersede any in-flight source start so its completion can't reintroduce
		// isTransitioningBetweenTracks while the (now cancelled) start is still blocked
		sourceStartToken++
		isTransitioningBetweenTracks = false
		streamFailed = false
		stallDetector.reset()
		viewModelScope.launch { rodio.clear() }
		_uiState.update {
			it.copy(
				queue = emptyList(),
				currentSong = null,
				currentIndex = -1,
				progress = 0f,
				isPaused = true
			)
		}
		scrobbleManager.onPlayStateChanged(false)
	}

	override fun resume() {
		stallDetector.reset()
		viewModelScope.launch {
			if (rodio.isEmpty() ?: false) {
				// Empty (e.g. restored but not yet playing — syncPlayerWithState clears rodio):
				// rodio.play() on an empty source would only flip the native paused flag while
				// staying empty, which the progress loop then reads as a natural end and skips
				// the visible song. Start it properly instead.
				playAt(_uiState.value.currentIndex)
			} else if (rodio.isPaused() ?: true) {
				rodio.play()
				streamFailed = false
				_uiState.update { it.copy(isPaused = false) }
				scrobbleManager.onPlayStateChanged(true)
			} else {
				// rodio is playing but our state says paused (e.g. a failed source briefly
				// marked us paused): resync the button instead of doing nothing.
				streamFailed = false
				_uiState.update { it.copy(isPaused = false) }
			}
		}
	}

	override fun pause() {
		viewModelScope.launch { rodio.pause() }
		_uiState.update { it.copy(isPaused = true) }
		scrobbleManager.onPlayStateChanged(false)
	}

	override fun next() {
		if (_uiState.value.currentIndex + 1 < _uiState.value.queue.size) {
			playAt(_uiState.value.currentIndex + 1)
		}
	}

	override fun previous() {
		if (_uiState.value.currentIndex - 1 >= 0) {
			playAt(_uiState.value.currentIndex - 1)
		} else {
			seek(0f)
		}
	}

	override fun toggleShuffle() {
		_uiState.update { it.copy(isShuffleEnabled = !it.isShuffleEnabled) }
	}

	override fun toggleRepeat() {
		_uiState.update {
			it.copy(repeatMode = if (it.repeatMode == 0) 1 else 0)
		}
	}

	override fun shufflePlay(collection: DomainSongCollection) {
		val shuffledSongs = playable(collection.songs).ifEmpty { return }.shuffled()
		playLog.recordCollection(collection)
		_uiState.update { state ->
			state.copy(
				queue = shuffledSongs,
				currentIndex = 0,
				currentSong = shuffledSongs.firstOrNull()
			)
		}
		playAt(0)
	}

	override fun setPlaybackSpeed(value: Float) {
		_uiState.update { it.copy(playbackSpeed = value) }
	}

	override fun seek(normalized: Float) {
		// the song's own duration, the same one the progress bar divides by
		val durationMs = _uiState.value.currentSong?.duration?.inWholeMilliseconds ?: 0L
		if (durationMs <= 0) return
		val targetMs = (durationMs * normalized).toLong().coerceIn(0L, durationMs)
		_uiState.update { it.copy(progress = normalized) }
		viewModelScope.launch(Dispatchers.IO) {
			if (rodio.isSeekable()) {
				runCatching { rodio.seekToMs(targetMs) }
			} else {
				// HTTP/stream: rodio can't seek remote streams — restart the stream, no re-spool
				val song = _uiState.value.currentSong ?: return@launch
				val wasPaused = rodio.isPaused() ?: _uiState.value.isPaused
				playStreamingFallback(song)
				if (wasPaused) pause()
			}
		}
	}

	override fun setVolume(value: Float) {
		val v = value.coerceIn(0f, 1f)
		volume.value = v
		viewModelScope.launch { applyVolume() }
		preferenceManager.playerVolume = v
	}

	override fun syncPlayerWithState(state: PlayerUiState) {
		// A restored state: no audio started, unless it was playing (a queue brought back by Undo).
		swappedAwayJob?.cancel()
		swappedAwayJob = null
		// supersede any in-flight source start (see clearQueue)
		sourceStartToken++
		isTransitioningBetweenTracks = false
		streamFailed = false
		stallDetector.reset()
		viewModelScope.launch {
			rodio.clear()
			val durationMs = state.currentSong?.duration?.inWholeMilliseconds ?: 0L
			if (!state.isPaused) playAt(state.currentIndex, (durationMs * state.progress).toLong())
		}
	}

	/**
	 * The output stopped consuming the source (see [OutputStallDetector]): drop it so the next
	 * source start opens a fresh one, and start this song on it from where the old output had got
	 * to. rodio can't be told to let go of a device that went away — it goes on reporting a
	 * playing, non-empty source — but closing doesn't wait for a parked callback, and the start
	 * decides for itself whether the new output takes the source (reporting it through the usual
	 * stream-failure path if it doesn't).
	 */
	private fun rebuildOutput() {
		Logger.w("DesktopMediaPlayerViewModel", "No audio progress; rebuilding the audio output")
		// the last position the engine reported: the new output would start the song over
		val resumeFrom = lastPositionMs
		val song = _uiState.value.currentSong
		val radioUrl = song?.filePath?.takeIf { song.id.startsWith("radio_") }
		rodio.close()
		if (radioUrl != null) {
			// a live stream has neither a position nor a Subsonic id: restart its own URL
			// (playAt would stream it as if it were a song and fail)
			viewModelScope.launch { startRadioStream(radioUrl, song.id) }
			return
		}
		playAt(_uiState.value.currentIndex, startPosMs = resumeFrom)
	}

	/** A rebuild didn't get audio going again: stop pretending to play, and say so. */
	private fun giveUpOnOutput() {
		Logger.w("DesktopMediaPlayerViewModel", "Audio output still dead after rebuilding; pausing")
		streamFailed = true
		pause()
		snackBarManager.notify(Res.string.notice_stream_failed, "the audio output stopped responding")
	}

	private fun progress(positionMs: Long, song: DomainSong? = _uiState.value.currentSong): Float {
		val durationMs = song?.duration?.inWholeMilliseconds ?: 0L
		if (durationMs <= 0) return 0f
		val pos = positionMs.coerceIn(0L, durationMs)
		return (pos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
	}

	private fun onTrackEnded() {
		val now = System.currentTimeMillis()
		if (now - lastTrackEndTime < 1000) {
			rapidEndCount++
		} else {
			rapidEndCount = 0
		}
		lastTrackEndTime = now

		if (rapidEndCount >= 3) {
			Logger.w("DesktopMediaPlayerViewModel", "Rapid track ending detected, pausing playback")
			pause()
			return
		}

		scrobbleManager.onPlayStateChanged(false)
		when {
			_uiState.value.repeatMode == 1 -> playAt(_uiState.value.currentIndex)
			_uiState.value.currentIndex + 1 < _uiState.value.queue.size -> playAt(_uiState.value.currentIndex + 1)
			else -> pause()
		}
	}
}

package eu.depau.loak.domain.history

import eu.depau.loak.data.database.dao.PlayLogDao
import eu.depau.loak.data.database.dao.SongDao
import eu.depau.loak.data.database.dao.SyncActionDao
import eu.depau.loak.data.database.entities.SyncActionType
import eu.depau.loak.data.database.mappers.toDomainModel
import eu.depau.loak.domain.discover.LibraryMatcher
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.util.IoDispatcher
import kotlinx.coroutines.withContext

/** One listen on the Listening history screen. */
data class HistoryListen(
	/** Epoch seconds. */
	val at: Long,
	/** The library song it was, or null when the library has none: shown, but plays nothing. */
	val song: DomainSong?,
	val title: String = song?.title.orEmpty(),
	val artist: String? = song?.artistName,
	/** The source's own image, for a listen the library does not have. */
	val imageUrl: String? = null
)

/** One page of the history, newest first, and where the next one starts (null: none). */
data class HistoryPage(val listens: List<HistoryListen>, val next: Long?)

/**
 * Song by song, what was listened to, newest first: the picked remote source's listens when
 * there is one (as the Recap reads it alone), else this device's play log.
 */
class HistoryFeed(
	private val registry: HistorySourceRegistry,
	private val matcher: LibraryMatcher,
	private val playLogDao: PlayLogDao,
	private val songDao: SongDao,
	private val syncActionDao: SyncActionDao
) {
	/** The source the history is read from, or null for this device's play log. */
	fun source(): RemoteHistorySource? = registry.current()

	/**
	 * The [PAGE] listens before [before] (epoch seconds) in [source], or this device's play log
	 * without one. Null when [source] cannot be read.
	 */
	suspend fun page(source: RemoteHistorySource?, before: Long): HistoryPage? =
		withContext(IoDispatcher) {
			if (source == null) {
				val plays = playLogDao.playsBefore(before, PAGE)
				val songs = songsById(plays.map { it.songId })
				// a play whose song left the library has nothing to show it by
				return@withContext HistoryPage(
					plays.mapNotNull { play ->
						songs[play.songId]?.let { HistoryListen(play.playedAt, it) }
					},
					next = plays.takeIf { it.size == PAGE }?.last()?.playedAt
				)
			}
			val listens = source.recentListens(0, before, PAGE) ?: return@withContext null
			val ids = listens.map { matcher.songIdOf(it.title, it.artist, it.mbid, it.isrc) }
			// plays the server never got (offline, a failed scrobble) cannot be in any source yet;
			// those it got and forwarded are there, those it did not forward are not knowable
			val pending = syncActionDao.getPendingActions()
				.filter { it.actionType == SyncActionType.SCROBBLE }
			val songs = songsById(ids.filterNotNull() + pending.map { it.itemId })
			remotePage(
				listens.zip(ids) { listen, id -> listen to id?.let(songs::get) },
				pending.mapNotNull { action ->
					songs[action.itemId]?.let { HistoryListen(action.time.epochSeconds, it) }
				},
				before,
				PAGE
			)
		}

	private suspend fun songsById(ids: List<String>): Map<String, DomainSong> = ids
		.distinct()
		.chunked(MAX_QUERY_IDS)
		.flatMap { songDao.getSongsByIds(it) }
		.map { it.toDomainModel() }
		.associateBy { it.id }

	private companion object {
		/** A screenful or two: the next page is asked for as the list nears its end. */
		const val PAGE = 50
		const val MAX_QUERY_IDS = 900
	}
}

/**
 * A page of a remote source: [listens] as it answered for everything before [before] (asked for
 * at most [limit]), each with the library song it matched, merged with this device's [pending]
 * plays that fall in the same stretch of time. A full page ends at its oldest listen; the pending
 * plays older than it wait for the next page, and the last page takes all that are left.
 */
fun remotePage(
	listens: List<Pair<RemoteListen, DomainSong?>>,
	pending: List<HistoryListen>,
	before: Long,
	limit: Int
): HistoryPage {
	// a source whose `to` includes its end hands back the listen the page before ended on
	val shown = listens.filter { it.first.at < before }
	val next = shown.lastOrNull()?.first?.at?.takeIf { listens.size >= limit }
	val own = pending.filter { it.at < before && it.at >= (next ?: Long.MIN_VALUE) }
	val remote = shown.map { (listen, song) ->
		HistoryListen(listen.at, song, listen.title, listen.artist, listen.imageUrl)
	}
	return HistoryPage((remote + own).sortedByDescending { it.at }, next)
}

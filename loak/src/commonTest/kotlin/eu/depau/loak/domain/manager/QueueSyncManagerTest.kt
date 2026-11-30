package eu.depau.loak.domain.manager

import com.russhwolf.settings.Settings
import eu.depau.loak.TestFakes
import eu.depau.loak.data.database.dao.SongDao
import eu.depau.loak.data.database.entities.SongEntity
import eu.depau.loak.data.database.mappers.toDomainModel
import eu.depau.loak.domain.models.DomainExplicitStatus
import eu.depau.loak.domain.models.settings.StartupQueue
import eu.depau.loak.ui.core.PlayerUiState
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * CF-QS (queue sync) at the logic layer: the real [QueueSyncManager] talks to a fake Subsonic
 * server (Ktor MockEngine) through the SessionManager engine seam, with a fake [SongDao] that
 * knows the server's songs. No network, no Room, no UI — covers server-queue push/pull
 * (`fetch`/`save`) and the startup-state reconciliation.
 */
class QueueSyncManagerTest {

	/**
	 * Settings backend for the preferences under test. NOTE: `Settings()` without arguments on
	 * JVM/desktop is `PreferencesSettings(Preferences.userRoot())` — a shared, persistent store
	 * that leaks values across tests in the same JVM. Tests that depend on a preference must set
	 * it explicitly instead of assuming a fresh default.
	 */
	private fun settings(): Settings = Settings()

	/**
	 * An in-memory [SongDao]: only [SongDao.getSongsByIds] is reached by queue sync, but the
	 * interface is Room-wide so the rest are no-ops.
	 */
	private fun fakeSongDao(vararg songs: SongEntity) = object : SongDao {
		private val byId = songs.associateBy { it.songId }
		override suspend fun getSongById(songId: String): SongEntity? = byId[songId]
		override suspend fun updateSongStarredAt(songId: String, starredAt: Instant?) {}
		override suspend fun updateSongRating(songId: String, userRating: Int) {}
		override suspend fun insertSongsIgnoringConflicts(songs: List<SongEntity>) {}
		override suspend fun updateSongs(songs: List<SongEntity>) {}
		override suspend fun getAllSongs(): List<SongEntity> = byId.values.toList()
		override suspend fun getSongsPage(limit: Int, offset: Int): List<SongEntity> =
			byId.values.drop(offset).take(limit)
		override suspend fun getSongCount(): Int = byId.size
		override suspend fun getStarredSongCount(): Int = byId.values.count { it.starredAt != null }
		override suspend fun getSongsByAlbumId(albumId: String): List<SongEntity> = emptyList()
		override suspend fun getSongsByAlbumIds(albumIds: List<String>): List<SongEntity> =
			emptyList()
		override suspend fun getLibrarySongIds(): List<String> = emptyList()
		override suspend fun deleteSong(songId: String) {}
		override suspend fun isSongStarred(songId: String): Boolean = false
		override fun observeSongStarred(songId: String): Flow<Boolean> = flowOf(false)
		override suspend fun getSongRating(songId: String): Int? = null
		override suspend fun clearAllSongs() {}
		override suspend fun getAllSongIds(): List<String> = byId.keys.toList()
		override suspend fun getSongsByIds(ids: List<String>): List<SongEntity> =
			ids.mapNotNull { byId[it] }
		override suspend fun getSongIdsIn(ids: List<String>): List<String> = ids.filter { it in byId }
		override suspend fun getRandomSongs(count: Int): List<SongEntity> =
			byId.values.take(count)
		override suspend fun searchSongsList(query: String): List<SongEntity> = emptyList()
		override suspend fun getSongsByArtistId(artistId: String): List<SongEntity> = emptyList()
	}

	/**
	 * A fake Subsonic server: `ping`/`getUser` succeed by default, every `.view` endpoint not
	 * given a body answers an empty ok response, and given bodies are served under their exact
	 * path suffix. `/getOpenSubsonicExtensions.view` advertises `formPost` only, so queue save
	 * takes the form-POST path and fetch the classic `getPlayQueue`. GET/POST requests to
	 * `.view` endpoints are captured in [getLog]/[postLog].
	 */
	private fun fakeServer(vararg bodies: Pair<String, String>): FakeServer {
		val getLog = mutableListOf<String>()
		val postLog = mutableListOf<Map<String, List<String>>>()
		val handlers = bodies.toMap()
		val engine = MockEngine { request ->
			val path = request.url.encodedPath
			when {
				path.endsWith(".view") && request.method == HttpMethod.Post -> {
					val form = (request.body as? FormDataContent)?.formData?.entries()
						?.associate { it.key to it.value }
						.orEmpty()
					postLog.add(form)
					respond(okJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
				}

				path.endsWith("getOpenSubsonicExtensions.view") -> respond(
					extensionsJson,
					HttpStatusCode.OK,
					headersOf(HttpHeaders.ContentType, "application/json"),
				)

				path.endsWith(".view") -> {
					getLog.add(path.substringAfterLast('/'))
					val body = handlers.entries.firstOrNull { path.endsWith(it.key) }?.value ?: okJson
					respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
				}

				else -> respond(TestFakes.getUserJson, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
			}
		}
		return FakeServer(engine, getLog, postLog)
	}

	private class FakeServer(
		val engine: MockEngine,
		val getLog: MutableList<String>,
		val postLog: MutableList<Map<String, List<String>>>,
	)

	private fun sessionManager(engine: MockEngine, prefs: PreferenceManager): SessionManager {
		val settings = Settings()
		prefs.deviceName = "Test Box"
		val conn = ConnectivityManager(NetworkMonitor(), prefs)
		val stats = NetworkStatsManager(TestFakes.fakeNetworkStatsDao(), conn)
		return SessionManager(settings, prefs, stats, conn, engine)
	}

	private fun manager(
		fake: FakeServer,
		prefs: PreferenceManager,
		vararg localSongs: SongEntity,
	) = QueueSyncManager(sessionManager(fake.engine, prefs), prefs, fakeSongDao(*localSongs))

	@Test
	fun fetchReturnsTheServerQueue() = runBlocking {
		val fake = fakeServer("/getPlayQueue.view" to playQueueJson)
		val prefs = PreferenceManager(settings())
		val manager = manager(fake, prefs, song("s1"), song("s2"), song("s3"))

		val queue = manager.fetch()

		assertEquals(listOf("s1", "s2", "s3"), queue?.songs?.map { it.id })
		assertEquals(1, queue?.currentIndex, "current index points at the current song")
		assertEquals(10_000, queue?.positionMs)
		assertEquals("Lo'ak (Other Phone)", queue?.changedBy)
		assertEquals("2026-10-10T12:00:00Z", queue?.changed?.toString(), "changed parses as Instant")
		assertTrue("getPlayQueue.view" in fake.getLog, "fetch asks the classic endpoint")
	}

	@Test
	fun fetchDropsSongsTheLibraryHasNotSeen() = runBlocking {
		// the server queue references s1, s2 and s3, but the library only knows s1
		val fake = fakeServer("/getPlayQueue.view" to playQueueJson)
		val prefs = PreferenceManager(settings())
		val manager = manager(fake, prefs, song("s1"))

		val queue = manager.fetch()

		assertEquals(listOf("s1"), queue?.songs?.map { it.id }, "unknown songs are dropped")
		assertEquals(0, queue?.currentIndex, "the first known song becomes the current one")
	}

	@Test
	fun savePushesTheQueueAndClearsPickedUp() = runBlocking {
		val fake = fakeServer()
		val prefs = PreferenceManager(settings())
		val manager = manager(fake, prefs, song("s1"), song("s2"))
		manager.markPickedUp(remote("Lo'ak (Other Phone)"))
		val state = PlayerUiState(
			queue = listOf(song("s1").toDomainModel(), song("s2").toDomainModel()),
			currentIndex = 1,
			progress = 0.5f
		)

		manager.save(state)

		val post = fake.postLog.single()
		assertEquals(listOf("s1", "s2"), post["id"], "both songs are pushed")
		assertEquals(listOf("s2"), post["current"], "the current song is sent by id")
		assertEquals(listOf("60000"), post["position"], "position is duration * progress")
		assertNull(manager.pickedUpFrom.value, "saving drops the picked-up marker")
	}

	@Test
	fun markPickedUpOnlySetForOtherClients() = runBlocking {
		val fake = fakeServer()
		val prefs = PreferenceManager(settings())
		val manager = manager(fake, prefs, song("s1"))

		// this device saved it: no pick-up shown
		manager.markPickedUp(remote("Lo'ak (Test Box)"))
		assertNull(manager.pickedUpFrom.value, "this device's own save is not a pick-up")

		manager.markPickedUp(remote("Other App"))
		assertEquals("Other App", manager.pickedUpFrom.value?.changedBy)
	}

	@Test
	fun startupStateServerKeepsTheLocalQueueWithoutFetching() = runBlocking {
		val fake = fakeServer("/getPlayQueue.view" to playQueueJson)
		val prefs = PreferenceManager(settings())
		prefs.queueSyncEnabled = true
		prefs.startupQueue = StartupQueue.Server
		val manager = manager(fake, prefs, song("s1"), song("s2"), song("s3"))
		val local = PlayerUiState(queue = listOf(song("s9").toDomainModel()), currentIndex = 0)

		val state = manager.startupState(local)

		assertEquals(listOf("s9"), state?.queue?.map { it.id }, "the local queue comes up first")
		assertTrue(
			fake.getLog.none { it == "getPlayQueue.view" },
			"startup no longer fetches: the server's queue is offered by the foreground check, not adopted at boot"
		)
	}

	@Test
	fun decisionAdoptsWhenThisDeviceHasBeenIdle() = runBlocking {
		val prefs = PreferenceManager(settings())
		val manager = manager(fakeServer(), prefs, song("s1"))
		manager.lastActivityMs = 10_000L // synced long ago
		val local = PlayerUiState(
			queue = listOf(song("s9").toDomainModel()), currentIndex = 0, isPaused = true
		)
		val now = 10_000L + QueueSyncManager.IDLE_WINDOW_MS + 1

		assertEquals(
			QueueSyncManager.Decision.Adopt,
			manager.decision(remote("Other App"), local, now),
			"an idle, paused device silently adopts the server queue"
		)
	}

	@Test
	fun decisionOffersWhenThisDeviceSyncedRecently() = runBlocking {
		val prefs = PreferenceManager(settings())
		val manager = manager(fakeServer(), prefs, song("s1"))
		manager.lastActivityMs = 10_000L // synced a moment ago
		val local = PlayerUiState(
			queue = listOf(song("s9").toDomainModel()), currentIndex = 0, isPaused = true
		)
		val now = 10_000L + QueueSyncManager.IDLE_WINDOW_MS - 1

		assertEquals(
			QueueSyncManager.Decision.Offer,
			manager.decision(remote("Other App"), local, now),
			"a recently-active device gets an offer, never a silent takeover"
		)
	}

	@Test
	fun decisionAdoptsWhenThisDeviceNeverSynced() = runBlocking {
		val prefs = PreferenceManager(settings())
		val manager = manager(fakeServer(), prefs, song("s1"))
		// fresh install: it never told the server anything; reset in case a previous test leaked
		manager.lastActivityMs = 0L
		val local = PlayerUiState(
			queue = listOf(song("s9").toDomainModel()), currentIndex = 0, isPaused = true
		)

		assertEquals(
			QueueSyncManager.Decision.Adopt,
			manager.decision(remote("Other App"), local, 10_000L),
			"a device that never synced resumes the foreign queue silently"
		)
	}

	@Test
	fun decisionDoesNotAdoptWhileThisDeviceIsPlaying() = runBlocking {
		val prefs = PreferenceManager(settings())
		val manager = manager(fakeServer(), prefs, song("s1"))
		manager.lastActivityMs = 10_000L // stale stamp
		val local = PlayerUiState(
			queue = listOf(song("s9").toDomainModel()), currentIndex = 0, isPaused = false
		)
		val now = 10_000L + QueueSyncManager.IDLE_WINDOW_MS + 1

		assertEquals(
			QueueSyncManager.Decision.Offer,
			manager.decision(remote("Other App"), local, now),
			"listening on this device never lets another queue take over silently"
		)
	}

	@Test
	fun decisionNothingForThisDevicesOwnSave() = runBlocking {
		val prefs = PreferenceManager(settings())
		val manager = manager(fakeServer(), prefs, song("s1"))
		manager.lastActivityMs = 10_000L
		val local = PlayerUiState(
			queue = listOf(song("s9").toDomainModel()), currentIndex = 0, isPaused = true
		)
		val now = 10_000L + 1

		assertEquals(
			QueueSyncManager.Decision.Nothing,
			manager.decision(remote("lo'ak (Test Box) "), local, now),
			"this device's own save, even re-cased by the server, is never offered back"
		)
		assertEquals(
			QueueSyncManager.Decision.Offer,
			manager.decision(remote("Lo'ak (Other Phone)"), local, now),
			"another Lo'ak device's save still is"
		)
	}

	@Test
	fun decisionNothingForTheSameOrNoQueues() = runBlocking {
		val prefs = PreferenceManager(settings())
		val manager = manager(fakeServer(), prefs, song("s1"))
		manager.lastActivityMs = 10_000L
		val now = 10_000L + QueueSyncManager.IDLE_WINDOW_MS + 1
		val local = PlayerUiState(
			queue = listOf(song("s1").toDomainModel()), currentIndex = 0, isPaused = true
		)

		assertEquals(
			QueueSyncManager.Decision.Nothing,
			manager.decision(remote("Other App").copy(songs = local.queue), local, now),
			"an identical server queue is nothing to act on"
		)
		assertEquals(
			QueueSyncManager.Decision.Nothing,
			manager.decision(null, local, now),
			"no server queue: nothing to act on"
		)
		assertEquals(
			QueueSyncManager.Decision.Nothing,
			manager.decision(remote("Other App"), PlayerUiState(), now),
			"no local queue: nothing to protect, the startup path handles it"
		)
	}

	@Test
	fun startupStateWithNothingReturnsNull() = runBlocking {
		val fake = fakeServer()
		val prefs = PreferenceManager(settings())
		prefs.startupQueue = StartupQueue.Nothing
		val manager = manager(fake, prefs)

		assertNull(manager.startupState(PlayerUiState()), "Nothing means no startup queue")
	}

	// --- wire shapes & fixtures ---

	private val okJson = """{"subsonic-response":{"status":"ok","version":"1.16.1"}}"""

	/** Advertises `formPost`: queue save uses form POST, fetch uses `getPlayQueue` (no index). */
	private val extensionsJson = """
		{"subsonic-response":{"status":"ok","version":"1.16.1","openSubsonic":true,"data":[
			{"name":"formPost","versions":[1]}
		]}}
	""".trimIndent()

	private val playQueueJson = """
		{"subsonic-response":{"status":"ok","version":"1.16.1","playQueue":{
			"entry":[
				{"id":"s1","title":"One"},
				{"id":"s2","title":"Two"},
				{"id":"s3","title":"Three"}
			],
			"current":"s2",
			"position":10000,
			"changed":"2026-10-10T12:00:00Z",
			"changedBy":"Lo'ak (Other Phone)"
		}}}
	""".trimIndent()

	private fun song(id: String) = SongEntity(
		songId = id,
		title = id,
		artistName = "Artist",
		artistId = "a1",
		albumTitle = null,
		belongsToAlbumId = null,
		parentId = null,
		comment = null,
		trackNumber = 1,
		discNumber = 1,
		isrc = emptyList(),
		year = 2024,
		genre = null,
		genres = emptyList(),
		moods = emptyList(),
		duration = 2.minutes,
		bpm = null,
		contributors = emptyList(),
		playCount = 0,
		userRating = null,
		averageRating = null,
		bitRate = null,
		bitDepth = null,
		sampleRate = null,
		audioChannelCount = null,
		replayGain = null,
		fileSize = 1000,
		fileExtension = "mp3",
		mimeType = "audio/mpeg",
		filePath = "/$id.mp3",
		starredAt = null,
		coverArtId = null,
		musicBrainzId = null,
		explicitStatus = DomainExplicitStatus.Unknown,
		artists = emptyList(),
		albumArtists = emptyList(),
		isExternal = false
	)

	private fun remote(changedBy: String) = ServerQueue(
		songs = listOf(song("s1").toDomainModel()),
		currentIndex = 0,
		positionMs = 0,
		changed = null,
		changedBy = changedBy
	)
}

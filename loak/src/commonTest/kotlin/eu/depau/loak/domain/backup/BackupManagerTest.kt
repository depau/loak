package eu.depau.loak.domain.backup

import com.materialkolor.PaletteStyle
import com.russhwolf.settings.Settings
import eu.depau.loak.TestFakes
import eu.depau.loak.data.database.dao.DownloadCollectionDao
import eu.depau.loak.data.database.dao.ManualDownloadDao
import eu.depau.loak.data.database.dao.PlayLogDao
import eu.depau.loak.data.database.entities.DownloadCollectionEntity
import eu.depau.loak.data.database.entities.DownloadCollectionType
import eu.depau.loak.data.database.entities.ManualDownloadEntity
import eu.depau.loak.domain.history.InMemorySettings
import eu.depau.loak.domain.manager.ConnectivityManager
import eu.depau.loak.domain.manager.EqualiserManager
import eu.depau.loak.domain.manager.LoginFailureException
import eu.depau.loak.domain.manager.NetworkMonitor
import eu.depau.loak.domain.manager.NetworkStatsManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.models.lyrics.LyricsConfig
import eu.depau.loak.domain.models.settings.EqualiserConfig
import eu.depau.loak.domain.models.settings.NavbarConfig
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The store half of a transfer, against a fake Subsonic server: what a snapshot carries, what a
 * selective restore leaves alone, and what a failed one must not have touched. No real settings,
 * no network, synthetic data only.
 */
class BackupManagerTest {

	private val getUserJson = """
		{"subsonic-response":{"status":"ok","version":"1.16.1","user":{
			"username":"demo","email":"demo@demo.navidrome.org","scrobblingEnabled":true,
			"folder":[],"roles":["STREAM","PLAYLIST","SHARE"]
		}}}
	""".trimIndent()

	private val refusedJson = """
		{"subsonic-response":{"status":"failed","version":"1.16.1",
			"error":{"code":40,"message":"Wrong username or password"}}}
	""".trimIndent()

	/** A server that answers anything, except [refuseHost], which rejects every call. */
	private fun server(refuseHost: String? = null) = MockEngine { request ->
		val refused = refuseHost != null && request.url.host == refuseHost
		val body = when {
			refused -> refusedJson
			request.url.encodedPath.endsWith("/getUser.view") -> getUserJson
			else -> """{"subsonic-response":{"status":"ok","version":"1.16.1"}}"""
		}
		respond(
			content = body,
			status = HttpStatusCode.OK,
			headers = headersOf(HttpHeaders.ContentType, "application/json")
		)
	}

	private class FakeCollectionDao : DownloadCollectionDao {
		private val rows = MutableStateFlow(emptyList<DownloadCollectionEntity>())
		override suspend fun upsert(entry: DownloadCollectionEntity) {
			rows.value = rows.value.filterNot { it.collectionId == entry.collectionId } + entry
		}

		override fun observeAll(): Flow<List<DownloadCollectionEntity>> = rows
		override suspend fun getAll(): List<DownloadCollectionEntity> = rows.value
		override suspend fun getById(collectionId: String) =
			rows.value.firstOrNull { it.collectionId == collectionId }

		override suspend fun delete(collectionId: String) {
			rows.value = rows.value.filterNot { it.collectionId == collectionId }
		}

		override suspend fun clearAll() {
			rows.value = emptyList()
		}
	}

	private class FakeManualDao : ManualDownloadDao {
		private val rows = MutableStateFlow(emptyList<String>())
		override suspend fun upsert(entry: ManualDownloadEntity) {
			rows.value = (rows.value + entry.songId).distinct()
		}

		override fun observeIds(): Flow<List<String>> = rows
		override suspend fun getAllIds(): List<String> = rows.value
		override suspend fun delete(songId: String) {
			rows.value = rows.value - songId
		}

		override suspend fun clearAll() {
			rows.value = emptyList()
		}
	}

	/** One device: the same preference store the session reads, and in-memory tables. */
	private class Fixture(engine: MockEngine) {
		val settings: Settings = InMemorySettings()
		val prefs = PreferenceManager(settings)
		private val connectivity = ConnectivityManager(NetworkMonitor(), prefs)
		private val stats = NetworkStatsManager(TestFakes.fakeNetworkStatsDao(), connectivity)
		val session = SessionManager(settings, prefs, stats, connectivity, engine)
		val playLog: PlayLogDao = TestFakes.fakePlayLogDao()
		val collections = FakeCollectionDao()
		val manual = FakeManualDao()
		val equaliser = EqualiserManager(settings)
		val manager = BackupManager(session, prefs, playLog, collections, manual, equaliserManager = equaliser)

		suspend fun signIn(url: String = "https://music.example", user: String = "alice") {
			session.login(url, user, "secret")
		}

		suspend fun plays() = playLog.playsBetween(0, Long.MAX_VALUE)
	}

	private fun account(
		url: String = "https://music.example",
		user: String = "alice",
		password: String = "secret",
		headers: String = "",
	) = BackupServer(url, user, password, headers)

	@Test
	fun settingsOnlyExportCarriesNoAccount() = runTest {
		val f = Fixture(server())
		f.signIn()

		val snapshot = f.manager.snapshot(setOf(BackupPart.SETTINGS))

		assertNull(snapshot.origin, "settings need no account")
		assertNull(snapshot.server)
		assertNotNull(snapshot.appSettings)
		assertEquals(setOf(BackupPart.SETTINGS), snapshot.parts)
		assertFalse(snapshot.hasSignIns, "no credential in a settings-only snapshot")
	}

	@Test
	fun settingsRestoreIncludesTabsPaletteLyricsAndEqualiser() = runTest {
		val source = Fixture(server())
		val destination = Fixture(server())
		val tabs = NavbarConfig.default.copy(tabs = NavbarConfig.default.tabs.reversed())
		val lyrics = LyricsConfig.Default.copy(providers = LyricsConfig.Default.providers.reversed())
		val equaliser = EqualiserConfig(bandCount = 1, bandLevels = mapOf(0 to 4f))
		source.prefs.navbarConfigText = Json.encodeToString(tabs)
		source.prefs.lyricsConfigText = Json.encodeToString(lyrics)
		source.prefs.pickPaletteStyle(PaletteStyle.Vibrant)
		source.equaliser.setConfig(equaliser)

		val snapshot = source.manager.snapshot(setOf(BackupPart.SETTINGS))
		destination.manager.restore(snapshot, setOf(BackupPart.SETTINGS))

		assertEquals(tabs, Json.decodeFromString<NavbarConfig>(destination.prefs.navbarConfigText))
		assertEquals(lyrics, Json.decodeFromString<LyricsConfig>(destination.prefs.lyricsConfigText))
		assertEquals(PaletteStyle.Vibrant, destination.prefs.customPaletteStyle)
		assertEquals(equaliser, destination.equaliser.config.value)
	}

	@Test
	fun defaultSettingsTravelAsNothingAndRestoreAsDefaults() = runTest {
		val source = Fixture(server())
		val destination = Fixture(server())
		source.prefs.swipeToSkip = !source.prefs.swipeToSkip
		val defaultGapless = destination.prefs.gaplessPlayback
		destination.prefs.gaplessPlayback = !defaultGapless

		val snapshot = source.manager.snapshot(setOf(BackupPart.SETTINGS))
		// only what differs from the default: the rest is what keeps a QR code small
		assertEquals(setOf("swipeToSkip"), snapshot.appSettings!!.keys)

		destination.manager.restore(snapshot, setOf(BackupPart.SETTINGS))
		assertEquals(source.prefs.swipeToSkip, destination.prefs.swipeToSkip)
		// the source had it at the default, so the restored setup has it there too
		assertEquals(defaultGapless, destination.prefs.gaplessPlayback)
	}

	@Test
	fun libraryExportCarriesItsOriginWithoutCredentials() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.manual.upsert(ManualDownloadEntity("s1"))
		f.collections.upsert(
			DownloadCollectionEntity("a1", DownloadCollectionType.ALBUM, createdAt = 42)
		)

		val snapshot = f.manager.snapshot(setOf(BackupPart.DOWNLOADS))

		assertEquals(BackupOrigin("https://music.example", "alice"), snapshot.origin)
		assertNull(snapshot.server, "downloads are not a sign-in")
		assertEquals(setOf(BackupPart.DOWNLOADS), snapshot.parts)
		assertEquals(listOf("s1"), snapshot.downloads?.songIds)
		assertEquals(listOf(BackupCollection("a1", DownloadCollectionType.ALBUM)), snapshot.downloads?.collections)
		assertFalse(snapshot.hasSignIns)
	}

	@Test
	fun anExportWithAPasswordReportsASignIn() = runTest {
		val f = Fixture(server())
		f.signIn()

		val snapshot = f.manager.snapshot(BackupPart.defaults)

		assertEquals(setOf(BackupPart.SERVER, BackupPart.INTEGRATIONS, BackupPart.SETTINGS), snapshot.parts)
		assertTrue(snapshot.hasSignIns, "the account's password is a real credential")
	}

	@Test
	fun anIntegrationHeaderAloneWarnsAboutSignIns() {
		val snapshot = BackupSnapshot(integrations = JsonObject(mapOf(
			"lidarrUrl" to JsonPrimitive("https://lidarr.example"),
			"lidarrCustomHeaders" to JsonPrimitive("Authorization: Bearer synthetic"),
		)))
		assertTrue(snapshot.hasSignIns)
	}

	@Test
	fun unselectedPartsAreLeftAlone() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.prefs.lidarrUrl = "https://lidarr.example"
		f.prefs.customHeaders = "X-Mine: yes"
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			server = account(headers = "X-Import: yes"),
			integrations = JsonObject(mapOf("lidarrUrl" to JsonPrimitive("https://imported.example"))),
			appSettings = JsonObject(mapOf("swipeToSkip" to JsonPrimitive(false))),
			downloads = BackupDownloads(songIds = listOf("s1")),
			history = listOf(BackupPlay("s1", 1_700_000_000)),
		)

		f.manager.restore(snapshot, setOf(BackupPart.SETTINGS))

		assertFalse(f.prefs.swipeToSkip, "the selected part landed")
		assertEquals("https://lidarr.example", f.prefs.lidarrUrl, "integrations were not selected")
		assertEquals("X-Mine: yes", f.prefs.customHeaders, "the account was not selected")
		assertEquals("alice", f.session.username)
		assertTrue(f.manual.getAllIds().isEmpty(), "downloads were not selected")
		assertTrue(f.plays().isEmpty(), "history was not selected")
	}

	@Test
	fun aDeviceNameInTheFileIsNeverRead() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.prefs.deviceName = "My Phone"
		val snapshot = BackupSnapshot(
			appSettings = JsonObject(
				mapOf(
					"deviceName" to JsonPrimitive("Evil <script>"),
					"swipeToSkip" to JsonPrimitive(false),
				)
			)
		)

		f.manager.restore(snapshot, setOf(BackupPart.SETTINGS))

		assertEquals("My Phone", f.prefs.deviceName, "the device name stays this device's own")
		assertFalse(f.prefs.swipeToSkip, "the rest of the group still applies")
	}

	@Test
	fun theMatchingAccountRestoresLibraryData() = runTest {
		val f = Fixture(server())
		f.signIn()
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			downloads = BackupDownloads(
				songIds = listOf("s1", "s2"),
				collections = listOf(BackupCollection("a1", DownloadCollectionType.ALBUM)),
			),
			history = listOf(BackupPlay("s1", 1_700_000_000), BackupPlay("s2", 1_700_000_100)),
		)
		val parts = setOf(BackupPart.DOWNLOADS, BackupPart.HISTORY)

		assertTrue(f.manager.canRestoreLibraryData(snapshot, parts))
		f.manager.restore(snapshot, parts)

		assertEquals(listOf("s1", "s2"), f.manual.getAllIds())
		assertEquals(listOf("a1"), f.collections.getAll().map { it.collectionId })
		assertEquals(2, f.plays().size)
	}

	@Test
	fun anotherAccountKeepsLibraryDataOut() = runTest {
		val f = Fixture(server())
		f.signIn()
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://other.example", "bob"),
			downloads = BackupDownloads(songIds = listOf("s1")),
			history = listOf(BackupPlay("s1", 1_700_000_000)),
		)
		val parts = setOf(BackupPart.DOWNLOADS, BackupPart.HISTORY)

		assertFalse(f.manager.canRestoreLibraryData(snapshot, parts))
		f.manager.restore(snapshot, parts)

		assertTrue(f.manual.getAllIds().isEmpty(), "another server's ids are never applied")
		assertTrue(f.plays().isEmpty())
	}

	@Test
	fun repeatingARestoreMergesInsteadOfDuplicating() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.collections.upsert(
			DownloadCollectionEntity("a1", DownloadCollectionType.ALBUM, createdAt = 42)
		)
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			downloads = BackupDownloads(
				songIds = listOf("s1", "s1"),
				collections = listOf(BackupCollection("a1", DownloadCollectionType.ALBUM)),
			),
			history = listOf(
				BackupPlay("s1", 1_700_000_000),
				BackupPlay("s1", 1_700_000_000),
				BackupPlay("s2", 1_700_000_100),
			),
		)
		val parts = setOf(BackupPart.DOWNLOADS, BackupPart.HISTORY)

		f.manager.restore(snapshot, parts)
		f.manager.restore(snapshot, parts)

		assertEquals(listOf("s1"), f.manual.getAllIds())
		assertEquals(1, f.collections.getAll().size)
		assertEquals(42, f.collections.getById("a1")?.createdAt, "a second restore keeps the first declaration")
		assertEquals(2, f.plays().size, "a play already in the log is not added twice")
	}

	@Test
	fun aFailedSignInLeavesTheOldAccountAlone() = runTest {
		val f = Fixture(server(refuseHost = "bad.example"))
		f.signIn()
		f.prefs.customHeaders = "X-Mine: yes"
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://bad.example", "bob"),
			server = account(url = "https://bad.example", user = "bob", headers = "X-Import: yes"),
			appSettings = JsonObject(mapOf("swipeToSkip" to JsonPrimitive(false))),
		)

		assertFailsWith<LoginFailureException> {
			f.manager.restore(snapshot, setOf(BackupPart.SERVER, BackupPart.SETTINGS))
		}

		assertTrue(f.session.isLoggedIn.value)
		assertEquals("https://music.example", f.session.instanceUrl)
		assertEquals("alice", f.session.username)
		assertEquals("secret", f.session.password)
		assertEquals("X-Mine: yes", f.prefs.customHeaders, "staged headers never became the stored ones")
		assertTrue(f.prefs.swipeToSkip, "nothing after the failed sign-in was applied either")
	}

	@Test
	fun aRestoredAccountSignsInWithItsOwnHeaders() = runTest {
		val f = Fixture(server())
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			server = account(headers = "X-Import: yes"),
		)

		f.manager.restore(snapshot, setOf(BackupPart.SERVER))

		assertTrue(f.session.isLoggedIn.value)
		assertEquals("alice", f.session.username)
		assertEquals("X-Import: yes", f.prefs.customHeaders)
	}

	@Test
	fun anImportedIntegrationDoesNotInheritThisDevicesHeaders() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.prefs.customHeaders = "X-Mine: secret"
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			server = account(headers = "X-Source: other"),
			integrations = JsonObject(
				mapOf(
					"audioMuseUrl" to JsonPrimitive("https://imported.example"),
					"audioMuseInheritServerHeaders" to JsonPrimitive(true),
					"lidarrInheritServerHeaders" to JsonPrimitive(true),
				)
			),
		)

		f.manager.restore(snapshot, setOf(BackupPart.INTEGRATIONS))

		assertEquals("https://imported.example", f.prefs.audioMuseUrl)
		assertEquals("X-Mine: secret", f.prefs.customHeaders)
		assertFalse(f.prefs.audioMuseInheritServerHeaders, "this device's headers stay off an imported address")
		assertFalse(f.prefs.lidarrInheritServerHeaders)
	}

	@Test
	fun importedHeadersDoNotGoToThisDevicesIntegrations() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.prefs.audioMuseUrl = "https://mine.example"
		f.prefs.audioMuseInheritServerHeaders = true
		f.prefs.customHeaders = "X-Mine: secret"
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			server = account(headers = "X-Source: other"),
		)

		f.manager.restore(snapshot, setOf(BackupPart.SERVER))

		assertEquals("X-Source: other", f.prefs.customHeaders)
		assertEquals("https://mine.example", f.prefs.audioMuseUrl, "the destination's own integration stays")
		assertFalse(f.prefs.audioMuseInheritServerHeaders, "imported headers stay off this device's address")
	}

	@Test
	fun bothHalvesFromOneFileKeepTheirPairing() = runTest {
		val f = Fixture(server())
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			server = account(headers = "X-Source: other"),
			integrations = JsonObject(
				mapOf(
					"audioMuseUrl" to JsonPrimitive("https://imported.example"),
					"audioMuseInheritServerHeaders" to JsonPrimitive(true),
				)
			),
		)

		f.manager.restore(snapshot, setOf(BackupPart.SERVER, BackupPart.INTEGRATIONS))

		assertEquals("X-Source: other", f.prefs.customHeaders)
		assertTrue(f.prefs.audioMuseInheritServerHeaders, "the pairing the source device had is kept")
	}

	@Test
	fun unchangedHeadersLeaveInheritanceAlone() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.prefs.customHeaders = "X-Same: yes"
		f.prefs.audioMuseInheritServerHeaders = true
		val snapshot = BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			server = account(headers = "X-Same: yes"),
		)

		f.manager.restore(snapshot, setOf(BackupPart.SERVER))

		assertTrue(f.prefs.audioMuseInheritServerHeaders, "nothing new is sent anywhere")
	}

	@Test
	fun replacesAccountOnlyWhenSignInChanges() = runTest {
		val f = Fixture(server())
		assertFalse(f.manager.replacesAccount(BackupSnapshot(server = account())))
		f.signIn()

		assertFalse(f.manager.replacesAccount(BackupSnapshot(server = account())))
		assertFalse(f.manager.replacesAccount(BackupSnapshot(BackupOrigin("https://music.example", "bob"))))
		assertTrue(f.manager.replacesAccount(BackupSnapshot(server = account(user = "bob"))))
		assertTrue(f.manager.replacesAccount(BackupSnapshot(server = account(url = "https://other.example"))))
		assertFalse(f.manager.replacesAccount(BackupSnapshot(appSettings = JsonObject(emptyMap()))))
	}

	@Test
	fun malformedSnapshotsAreRefused() {
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(origin = BackupOrigin("ftp://music.example", "alice")).validate()
		}
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(origin = BackupOrigin("https://music.example", " ")).validate()
		}
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(server = account(password = "")).validate()
		}
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(
				origin = BackupOrigin("https://music.example", "alice"),
				server = account(url = "https://other.example"),
			).validate()
		}
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(downloads = BackupDownloads(songIds = listOf("s1"))).validate()
		}
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(
				origin = BackupOrigin("https://music.example", "alice"),
				history = listOf(BackupPlay("s1", 0)),
			).validate()
		}
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(
				origin = BackupOrigin("https://music.example", "alice"),
				downloads = BackupDownloads(songIds = listOf(" ")),
			).validate()
		}
		assertFailsWith<BackupInvalidException> {
			BackupSnapshot(appSettings = JsonObject(mapOf("swipeToSkip" to JsonPrimitive("yes")))).validate()
		}
		// and a well-formed one passes
		BackupSnapshot(
			origin = BackupOrigin("https://music.example", "alice"),
			server = account(headers = "X-Token: abc"),
			downloads = BackupDownloads(songIds = listOf("s1")),
			history = listOf(BackupPlay("s1", 1_700_000_000)),
			appSettings = JsonObject(mapOf("swipeToSkip" to JsonPrimitive(false))),
		).validate()
	}

	@Test
	fun nothingIsWrittenWhenTheFileIsMalformed() = runTest {
		val f = Fixture(server())
		f.signIn()
		f.prefs.customHeaders = "X-Mine: yes"
		val snapshot = BackupSnapshot(
			server = account(url = "https://music.example", password = ""),
			appSettings = JsonObject(mapOf("swipeToSkip" to JsonPrimitive(false))),
		)

		assertFailsWith<BackupInvalidException> {
			f.manager.restore(snapshot, setOf(BackupPart.SERVER, BackupPart.SETTINGS))
		}

		assertEquals("X-Mine: yes", f.prefs.customHeaders)
		assertTrue(f.prefs.swipeToSkip)
	}
}

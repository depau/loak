package eu.depau.loak.domain.backup

import eu.depau.loak.data.database.dao.DownloadCollectionDao
import eu.depau.loak.data.database.dao.ManualDownloadDao
import eu.depau.loak.data.database.dao.PlayLogDao
import eu.depau.loak.data.database.entities.DownloadCollectionEntity
import eu.depau.loak.data.database.entities.ManualDownloadEntity
import eu.depau.loak.data.database.entities.PlayLogEntity
import eu.depau.loak.di.addSentryBreadcrumb
import eu.depau.loak.domain.manager.DownloadManager
import eu.depau.loak.domain.manager.LoginManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.SyncManager
import eu.depau.loak.domain.manager.normalizeInstanceUrl
import eu.depau.loak.domain.repositories.DbRepository
import kotlin.time.Clock

/**
 * Makes a [BackupSnapshot] from this device and applies one the user confirmed.
 *
 * Nothing here runs before the UI has confirmed: [restore] is the whole write path, and it
 * validates everything it can before it sends or stores anything. A proposed sign-in is proven
 * against its own server with its restored headers staged, so a rejected one leaves the stored
 * account, the headers and the library exactly as they were.
 */
internal class BackupManager(
	private val sessionManager: SessionManager,
	private val preferenceManager: PreferenceManager,
	private val playLogDao: PlayLogDao,
	private val downloadCollectionDao: DownloadCollectionDao,
	private val manualDownloadDao: ManualDownloadDao,
	private val dbRepository: DbRepository? = null,
	private val syncManager: SyncManager? = null,
	private val downloadManager: DownloadManager? = null,
	private val loginManager: LoginManager? = null,
) {
	/** The selected parts as this device holds them. An origin travels only where it is needed. */
	suspend fun snapshot(parts: Set<BackupPart>): BackupSnapshot {
		val signedIn = sessionManager.isLoggedIn.value &&
			sessionManager.instanceUrl.isNotBlank() &&
			sessionManager.username.isNotBlank()
		val url = if (signedIn) normalizeInstanceUrl(sessionManager.instanceUrl) else ""
		val username = if (signedIn) sessionManager.username else ""
		// library ids mean nothing without the account they came from, so they always bring it;
		// settings on their own don't need it and don't get it
		val wantsOrigin = signedIn && (
			BackupPart.SERVER in parts ||
				BackupPart.DOWNLOADS in parts ||
				BackupPart.HISTORY in parts
			)

		return BackupSnapshot(
			origin = if (wantsOrigin) BackupOrigin(url, username) else null,
			server = if (signedIn && BackupPart.SERVER in parts) {
				BackupServer(
					url = url,
					username = username,
					password = sessionManager.password,
					headers = preferenceManager.customHeaders,
				)
			} else null,
			integrations = if (BackupPart.INTEGRATIONS in parts) {
				preferenceManager.exportBackup(INTEGRATION_SETTINGS)
			} else null,
			appSettings = if (BackupPart.SETTINGS in parts) {
				preferenceManager.exportBackup(APP_SETTINGS)
			} else null,
			downloads = if (signedIn && BackupPart.DOWNLOADS in parts) {
				BackupDownloads(
					songIds = manualDownloadDao.getAllIds(),
					collections = downloadCollectionDao.getAll()
						.map { BackupCollection(it.collectionId, it.type) },
				)
			} else null,
			history = if (signedIn && BackupPart.HISTORY in parts) allPlays() else null,
		)
	}

	/** Whether the snapshot names an account other than the one signed in here. */
	fun replacesAccount(snapshot: BackupSnapshot): Boolean {
		val imported = snapshot.origin
			?: snapshot.server?.let { BackupOrigin(it.url, it.username) }
			?: return false
		if (!sessionManager.isLoggedIn.value) return true
		return normalizeInstanceUrl(sessionManager.instanceUrl) != normalizeInstanceUrl(imported.url) ||
			sessionManager.username != imported.username
	}

	/**
	 * Whether downloads and history can be applied: they are the imported account's data, so
	 * either that account is being restored too, or the one signed in here is the same. When it
	 * isn't, the UI greys these out and [restore] leaves them alone.
	 */
	fun canRestoreLibraryData(snapshot: BackupSnapshot, parts: Set<BackupPart>): Boolean {
		if (BackupPart.SERVER in parts && snapshot.server != null) return true
		val origin = snapshot.origin ?: return false
		if (!sessionManager.isLoggedIn.value) return false
		return normalizeInstanceUrl(sessionManager.instanceUrl) == normalizeInstanceUrl(origin.url) &&
			sessionManager.username == origin.username
	}

	/** Applies the selected parts. Throws [BackupInvalidException] or a login failure, having written nothing. */
	suspend fun restore(snapshot: BackupSnapshot, parts: Set<BackupPart>) {
		// everything checkable, before anything is sent or stored
		snapshot.validate()
		addSentryBreadcrumb("backup", "restore_started", data = mapOf("parts" to parts.size))

		val headersBefore = preferenceManager.customHeaders
		if (BackupPart.SERVER in parts) snapshot.server?.let { applyAccount(it) }
		if (BackupPart.INTEGRATIONS in parts) {
			snapshot.integrations?.applyBackup(INTEGRATION_SETTINGS, preferenceManager)
		}
		if (BackupPart.SETTINGS in parts) {
			snapshot.appSettings?.applyBackup(APP_SETTINGS, preferenceManager)
		}
		guardHeaderInheritance(snapshot, parts, headersBefore)

		if (!canRestoreLibraryData(snapshot, parts)) return
		if (BackupPart.DOWNLOADS in parts) snapshot.downloads?.let { applyDownloads(it) }
		if (BackupPart.HISTORY in parts) snapshot.history?.let { applyHistory(it) }
	}

	private suspend fun applyAccount(server: BackupServer) {
		val url = normalizeInstanceUrl(server.url)
		val headersBefore = preferenceManager.customHeaders
		val switched = !sessionManager.isLoggedIn.value ||
			normalizeInstanceUrl(sessionManager.instanceUrl) != url ||
			sessionManager.username != server.username

		// proven against its own server with its own headers staged: until it answers, the stored
		// account, the stored headers and every library row are untouched
		sessionManager.probeLogin(url, server.username, server.password, server.headers)

		preferenceManager.customHeaders = server.headers
		try {
			sessionManager.login(url, server.username, server.password)
		} catch (e: Exception) {
			preferenceManager.customHeaders = headersBefore
			throw e
		}

		if (switched) {
			// song, collection and play ids are only unique per server: nothing of the old
			// account may survive into the new library
			dbRepository?.removeEverything()
			playLogDao.clearAll()
			downloadCollectionDao.clearAll()
			manualDownloadDao.clearAll()
			syncManager?.pullLibrary()
		} else {
			syncManager?.triggerManualSync()
		}
		// the login and setup screens watch this: a restored account shows as connected
		loginManager?.loadUser()
	}

	private suspend fun applyDownloads(downloads: BackupDownloads) {
		downloads.songIds.forEach { manualDownloadDao.upsert(ManualDownloadEntity(it)) }
		val now = Clock.System.now().toEpochMilliseconds()
		downloads.collections.forEach {
			// a collection already declared here keeps the moment it was first declared
			downloadCollectionDao.upsert(
				DownloadCollectionEntity(
					collectionId = it.id,
					type = it.type,
					createdAt = downloadCollectionDao.getById(it.id)?.createdAt ?: now,
				)
			)
		}
		// the declarations are durable; the queue picks them up from here
		downloadManager?.pinDeclaredSongs()
		downloadManager?.kickAll()
	}

	/** Merges plays in: a play already in the log is left alone, so repeating a restore adds nothing. */
	private suspend fun applyHistory(plays: List<BackupPlay>) {
		val incoming = plays.distinctBy { it.songId to it.playedAt }
		if (incoming.isEmpty()) return
		val existing = playLogDao
			.playsBetween(incoming.minOf { it.playedAt }, incoming.maxOf { it.playedAt } + 1)
			.mapTo(hashSetOf()) { it.songId to it.playedAt }
		for (play in incoming) {
			if ((play.songId to play.playedAt) in existing) continue
			playLogDao.insert(PlayLogEntity(songId = play.songId, playedAt = play.playedAt))
		}
	}

	/**
	 * AudioMuse-AI and Lidarr can be told to also send the server's custom headers. That pairing
	 * only means anything while both halves come from the same place, so an imported integration
	 * address must never start receiving this device's headers, and imported headers must never
	 * start going to an integration address this device already had. Whatever can't be shown to
	 * be one pairing is switched off — the user can turn it back on in Settings.
	 */
	private fun guardHeaderInheritance(
		snapshot: BackupSnapshot,
		parts: Set<BackupPart>,
		headersBefore: String,
	) {
		val headersNow = preferenceManager.customHeaders
		val importedAccount = BackupPart.SERVER in parts && snapshot.server != null
		val importedIntegrations = BackupPart.INTEGRATIONS in parts && snapshot.integrations != null
		val safe = when {
			// both halves came out of this file: the pairing is the source device's own
			importedAccount && importedIntegrations -> true
			// imported integrations, paired with the very headers they were exported beside
			importedIntegrations ->
				snapshot.server?.headers != null && headersNow == snapshot.server.headers
			// this device's own integrations, and their headers didn't change
			else -> headersNow == headersBefore
		}
		if (safe) return
		preferenceManager.audioMuseInheritServerHeaders = false
		preferenceManager.lidarrInheritServerHeaders = false
		addSentryBreadcrumb("backup", "header_inheritance_reset")
	}

	private suspend fun allPlays(): List<BackupPlay> =
		playLogDao.playsBetween(0, Long.MAX_VALUE)
			.takeLast(BackupLimits.MAX_PLAYS)
			.map { BackupPlay(it.songId, it.playedAt) }
}

package eu.depau.loak.domain.backup

import androidx.compose.runtime.snapshots.Snapshot
import eu.depau.loak.data.database.dao.DownloadCollectionDao
import eu.depau.loak.data.database.dao.ManualDownloadDao
import eu.depau.loak.data.database.dao.PlayLogDao
import eu.depau.loak.data.database.entities.DownloadCollectionEntity
import eu.depau.loak.data.database.entities.ManualDownloadEntity
import eu.depau.loak.data.database.entities.PlayLogEntity
import eu.depau.loak.di.addSentryBreadcrumb
import eu.depau.loak.domain.manager.DownloadManager
import eu.depau.loak.domain.manager.EqualiserManager
import eu.depau.loak.domain.manager.LoginManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.SyncManager
import eu.depau.loak.domain.manager.normalizeInstanceUrl
import eu.depau.loak.domain.repositories.DbRepository
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
	private val equaliserManager: EqualiserManager? = null,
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
					songIds = downloadManager?.backupSongIds() ?: manualDownloadDao.getAllIds(),
					collections = downloadCollectionDao.getAll()
						.map { BackupCollection(it.collectionId, it.type) },
				)
			} else null,
			history = if (signedIn && BackupPart.HISTORY in parts) allPlays() else null,
			equaliser = equaliserManager?.config?.value?.takeIf { BackupPart.SETTINGS in parts },
		)
	}

	/** Whether the snapshot names an account other than the one signed in here. */
	fun replacesAccount(snapshot: BackupSnapshot): Boolean {
		val imported = snapshot.server ?: return false
		return sessionManager.isLoggedIn.value &&
			(normalizeInstanceUrl(sessionManager.instanceUrl) != normalizeInstanceUrl(imported.url) ||
				sessionManager.username != imported.username)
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

		val account = snapshot.server?.takeIf { BackupPart.SERVER in parts }
		val integrations = snapshot.integrations?.takeIf { BackupPart.INTEGRATIONS in parts }
		val sameHeaders = snapshot.server?.headers == preferenceManager.customHeaders
		if (account != null) applyAccount(account, clearInheritance = !sameHeaders)
		if (integrations != null) {
			applyIntegrations(integrations, keepInheritance = account != null || sameHeaders)
		}
		if (BackupPart.SETTINGS in parts) {
			snapshot.appSettings?.applyBackup(APP_SETTINGS, preferenceManager)
			snapshot.equaliser?.let { equaliserManager?.setConfig(it) }
		}

		if (canRestoreLibraryData(snapshot, parts)) {
			if (BackupPart.DOWNLOADS in parts) snapshot.downloads?.let { applyDownloads(it) }
			if (BackupPart.HISTORY in parts) snapshot.history?.let { applyHistory(it) }
		}
		if (account != null) {
			syncManager?.triggerManualSync()
			// the login and setup screens watch this: a restored account shows as connected
			loginManager?.loadUser()
		}
	}

	private suspend fun applyAccount(server: BackupServer, clearInheritance: Boolean) {
		val url = normalizeInstanceUrl(server.url)
		val switched = !sessionManager.isLoggedIn.value ||
			normalizeInstanceUrl(sessionManager.instanceUrl) != url ||
			sessionManager.username != server.username

		sessionManager.restoreLogin(url, server.username, server.password, server.headers) {
			// Clear the old library after authentication but before sync sees the new session.
			if (switched) {
				dbRepository?.removeEverything()?.getOrThrow()
				playLogDao.clearAll()
				downloadCollectionDao.clearAll()
				manualDownloadDao.clearAll()
				preferenceManager.lastFullSyncTime = 0L
				preferenceManager.lastScanCount = -1
				preferenceManager.lastQueueSyncMs = 0L
				preferenceManager.lastNewAlbumsNotifiedAt = 0L
			}
			if (clearInheritance) disableHeaderInheritance()
		}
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
	 * Publish address and credentials together. If a partial file names a new address without
	 * its credentials, don't let the destination's old credentials travel to the new address.
	 */
	private fun applyIntegrations(group: JsonObject, keepInheritance: Boolean) {
		fun changed(key: String, current: String): Boolean =
			(group[key] as? JsonPrimitive)?.content?.let { it != current } ?: false

		Snapshot.withMutableSnapshot {
			with(preferenceManager) {
				if (changed("audioMuseUrl", audioMuseUrl)) {
					audioMuseUsername = ""
					audioMusePassword = ""
					audioMuseToken = ""
					audioMuseCustomHeaders = ""
					audioMuseInheritServerHeaders = false
				}
				if (changed("lidarrUrl", lidarrUrl)) {
					lidarrApiKey = ""
					lidarrCustomHeaders = ""
					lidarrInheritServerHeaders = false
				}
				if (changed("koitoUrl", koitoUrl)) koitoApiKey = ""
			}
			group.applyBackup(INTEGRATION_SETTINGS, preferenceManager)
			if (!keepInheritance) disableHeaderInheritance()
		}
	}

	private fun disableHeaderInheritance() {
		preferenceManager.audioMuseInheritServerHeaders = false
		preferenceManager.lidarrInheritServerHeaders = false
	}

	private suspend fun allPlays(): List<BackupPlay> =
		playLogDao.playsBetween(0, Long.MAX_VALUE)
			.map { BackupPlay(it.songId, it.playedAt) }
}

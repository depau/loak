package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import eu.depau.loak.domain.backup.BackupPart
import eu.depau.loak.domain.backup.BackupSnapshot
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.subtitle_backup_part_downloads
import eu.depau.loak.generated.resources.subtitle_backup_part_history
import eu.depau.loak.generated.resources.subtitle_backup_part_integrations
import eu.depau.loak.generated.resources.subtitle_backup_part_server
import eu.depau.loak.generated.resources.subtitle_backup_part_settings
import eu.depau.loak.generated.resources.title_backup_part_downloads
import eu.depau.loak.generated.resources.title_backup_part_history
import eu.depau.loak.generated.resources.title_backup_part_integrations
import eu.depau.loak.generated.resources.title_backup_part_server
import eu.depau.loak.generated.resources.title_backup_part_settings
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.filled.Dns
import eu.depau.loak.icons.filled.Sparkle
import eu.depau.loak.icons.outlined.Download
import eu.depau.loak.icons.outlined.History
import eu.depau.loak.icons.outlined.Tune
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform
import eu.depau.loak.domain.backup.BackupFormat
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.generated.resources.title_backup_scan_invalid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the backup flow carries from one screen to the next: what to hand over, and a backup
 * read from a code or a file until the user restores it or walks away.
 *
 * A Koin singleton held in memory only: nothing here is saved state, so no backup, password
 * or account detail of it reaches disk, a log or a crash report. [clear] drops it as soon as
 * the flow is over.
 */
internal class BackupSession {
	/** What to transfer, chosen on Create; kept while the QR page falls back to a file. */
	var createParts by mutableStateOf(BackupPart.defaults)

	/** A chosen file, until it is unlocked. */
	var fileBytes by mutableStateOf<ByteArray?>(null)
		private set

	var snapshot by mutableStateOf<BackupSnapshot?>(null)
		private set

	fun selectFile(bytes: ByteArray) {
		fileBytes = bytes
	}

	/** The backup, once it is read: the file's bytes are no longer needed and go. */
	fun decoded(snapshot: BackupSnapshot) {
		this.snapshot = snapshot
		fileBytes = null
	}

	fun clear() {
		fileBytes = null
		snapshot = null
	}
}

/**
 * Reads a restore link (a backup QR code read by the phone's camera, which the system opened
 * Lo'ak with) into the session, as a scan in Lo'ak would. False, and a snackbar saying so, when
 * it isn't a Lo'ak backup; the caller then stays where it is.
 */
suspend fun readBackupLink(link: String): Boolean {
	val koin = KoinPlatform.getKoin()
	val snapshot = try {
		withContext(Dispatchers.Default) { BackupFormat.fromQr(link) }
	} catch (e: CancellationException) {
		throw e
	} catch (_: Throwable) {
		koin.get<SnackBarManager>().notify(Res.string.title_backup_scan_invalid)
		return false
	}
	koin.get<BackupSession>().decoded(snapshot)
	return true
}

/** The row's icon, as on Create and on Review. */
internal val BackupPart.icon: ImageVector
	get() = when (this) {
		BackupPart.SERVER -> Icons.Filled.Dns
		BackupPart.INTEGRATIONS -> Icons.Filled.Sparkle
		BackupPart.SETTINGS -> Icons.Outlined.Tune
		BackupPart.DOWNLOADS -> Icons.Outlined.Download
		BackupPart.HISTORY -> Icons.Outlined.History
	}

@Composable
internal fun BackupPart.title() = stringResource(
	when (this) {
		BackupPart.SERVER -> Res.string.title_backup_part_server
		BackupPart.INTEGRATIONS -> Res.string.title_backup_part_integrations
		BackupPart.SETTINGS -> Res.string.title_backup_part_settings
		BackupPart.DOWNLOADS -> Res.string.title_backup_part_downloads
		BackupPart.HISTORY -> Res.string.title_backup_part_history
	}
)

@Composable
internal fun BackupPart.subtitle() = stringResource(
	when (this) {
		BackupPart.SERVER -> Res.string.subtitle_backup_part_server
		BackupPart.INTEGRATIONS -> Res.string.subtitle_backup_part_integrations
		BackupPart.SETTINGS -> Res.string.subtitle_backup_part_settings
		BackupPart.DOWNLOADS -> Res.string.subtitle_backup_part_downloads
		BackupPart.HISTORY -> Res.string.subtitle_backup_part_history
	}
)

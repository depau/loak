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

/** Where a backup came from. */
internal enum class BackupSource { Qr, File }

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

	var source by mutableStateOf<BackupSource?>(null)
		private set

	/** A chosen file, until it is unlocked. */
	var fileBytes by mutableStateOf<ByteArray?>(null)
		private set

	var snapshot by mutableStateOf<BackupSnapshot?>(null)
		private set

	fun read(source: BackupSource, bytes: ByteArray? = null) {
		this.source = source
		fileBytes = bytes
		snapshot = null
	}

	/** The backup, once it is read: the file's bytes are no longer needed and go. */
	fun decoded(snapshot: BackupSnapshot) {
		this.snapshot = snapshot
		fileBytes = null
	}

	fun clear() {
		source = null
		fileBytes = null
		snapshot = null
	}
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

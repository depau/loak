package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import eu.depau.loak.domain.backup.BackupFormat

/** Why a picked file could not be read or written. The reason never carries anything from it. */
internal enum class BackupFileReason {
	/** The file is larger than [BackupFormat.maxFileBytes]. */
	TooLarge,

	/** The file could not be opened or read. */
	Unreadable,

	/** The destination could not be opened or written. */
	Unwritable,
}

internal class BackupFileException(val reason: BackupFileReason) :
	Exception("backup file failed: $reason")

/**
 * The platform's own pickers for a backup file: SAF on Android, the document picker on iOS, a
 * native dialog on desktop, a file input and a download on the web.
 *
 * Bytes only ever move on an explicit user action, and never more than
 * [BackupFormat.maxFileBytes]. Backing out is not an error: [open] returns null and [save]
 * returns false. Anything else that goes wrong throws [BackupFileException].
 */
internal interface BackupFiles {
	/** The backup the user picked, or null if they cancelled. */
	suspend fun open(): ByteArray?

	/** Writes [bytes] as [fileName] where the user chose; false if they cancelled. */
	suspend fun save(fileName: String, bytes: ByteArray): Boolean
}

@Composable
internal expect fun rememberBackupFiles(): BackupFiles

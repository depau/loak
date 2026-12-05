package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.LocalAwtWindow
import eu.depau.loak.domain.backup.BackupFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.awt.Dialog
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Window
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun rememberBackupFiles(): BackupFiles {
	val window = LocalAwtWindow.current
	return remember(window) { DesktopBackupFiles(window) }
}

/** The native dialog, modal to the app's window; one dialog at a time, size bound before reading. */
private class DesktopBackupFiles(private val parent: Window?) : BackupFiles {
	private val gate = Mutex()

	override suspend fun open(): ByteArray? = gate.withLock {
		val file = choose(FileDialog.LOAD, null) ?: return@withLock null
		if (file.length() > BackupFormat.maxFileBytes) {
			throw BackupFileException(BackupFileReason.TooLarge)
		}
		withContext(Dispatchers.IO) { readBounded(file) }
	}

	override suspend fun save(fileName: String, bytes: ByteArray): Boolean = gate.withLock {
		val file = choose(FileDialog.SAVE, fileName.substringAfterLast('/')) ?: return@withLock false
		withContext(Dispatchers.IO) {
			try {
				file.parentFile?.mkdirs()
				file.writeBytes(bytes)
				true
			} catch (e: Exception) {
				throw BackupFileException(BackupFileReason.Unwritable)
			}
		}
	}

	/** Runs the native dialog on the event thread, blocking this one until it is dismissed. */
	private suspend fun choose(mode: Int, suggestedName: String?): File? = withContext(Dispatchers.IO) {
		var chosen: File? = null
		EventQueue.invokeAndWait {
			val dialog = when (val owner = parent) {
				is Dialog -> FileDialog(owner, "", mode)
				is Frame -> FileDialog(owner, "", mode)
				else -> FileDialog(null as Frame?, "", mode)
			}
			if (suggestedName != null) dialog.file = suggestedName
			try {
				dialog.isVisible = true
			} finally {
				dialog.dispose()
			}
			val directory = dialog.directory
			val name = dialog.file
			chosen = if (directory != null && name != null) File(directory, name) else null
		}
		chosen
	}

	private fun readBounded(file: File): ByteArray {
		try {
			FileInputStream(file).use { input ->
				val out = ByteArrayOutputStream()
				val buffer = ByteArray(8 * 1024)
				var total = 0
				while (true) {
					val read = input.read(buffer)
					if (read < 0) break
					total += read
					if (total > BackupFormat.maxFileBytes) {
						throw BackupFileException(BackupFileReason.TooLarge)
					}
					out.write(buffer, 0, read)
				}
				return out.toByteArray()
			}
		} catch (e: BackupFileException) {
			throw e
		} catch (e: Exception) {
			throw BackupFileException(BackupFileReason.Unreadable)
		}
	}
}

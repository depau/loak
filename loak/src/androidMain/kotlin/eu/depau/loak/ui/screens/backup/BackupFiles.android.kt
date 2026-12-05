package eu.depau.loak.ui.screens.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import eu.depau.loak.domain.backup.BackupFormat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream

private const val BACKUP_MIME = "application/octet-stream"

@Composable
internal actual fun rememberBackupFiles(): BackupFiles {
	val context = LocalContext.current
	val files = remember(context) { AndroidBackupFiles(context.contentResolver) }
	val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
		files.onOpened(it)
	}
	val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) {
		files.onSaved(it)
	}
	SideEffect {
		files.pickOpen = { open.launch(arrayOf("*/*")) }
		files.pickSave = { name -> save.launch(name) }
	}
	return files
}

/** The system file picker (SAF); one dialog at a time, and the size bound before reading. */
private class AndroidBackupFiles(private val resolver: ContentResolver) : BackupFiles {
	private val gate = Mutex()
	private var pendingOpen: CompletableDeferred<Uri?>? = null
	private var pendingSave: CompletableDeferred<Uri?>? = null

	var pickOpen: (() -> Unit)? = null
	var pickSave: ((String) -> Unit)? = null

	fun onOpened(uri: Uri?) {
		pendingOpen?.complete(uri)
		pendingOpen = null
	}

	fun onSaved(uri: Uri?) {
		pendingSave?.complete(uri)
		pendingSave = null
	}

	override suspend fun open(): ByteArray? = gate.withLock {
		val pending = CompletableDeferred<Uri?>()
		pendingOpen = pending
		pickOpen?.invoke() ?: throw BackupFileException(BackupFileReason.Unreadable)
		val uri = pending.await() ?: return@withLock null
		resolver.readBounded(uri)
	}

	override suspend fun save(fileName: String, bytes: ByteArray): Boolean = gate.withLock {
		val pending = CompletableDeferred<Uri?>()
		pendingSave = pending
		pickSave?.invoke(fileName) ?: throw BackupFileException(BackupFileReason.Unwritable)
		val uri = pending.await() ?: return@withLock false
		try {
			resolver.openOutputStream(uri)?.use { it.write(bytes) }
				?: throw BackupFileException(BackupFileReason.Unwritable)
		} catch (e: BackupFileException) {
			throw e
		} catch (e: Exception) {
			throw BackupFileException(BackupFileReason.Unwritable)
		}
		true
	}

	private fun ContentResolver.readBounded(uri: Uri): ByteArray {
		try {
			// the picker's own size, when it reports one, is checked before anything is read
			query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
				val column = cursor.getColumnIndex(OpenableColumns.SIZE)
				if (column >= 0 && cursor.moveToFirst() && !cursor.isNull(column) &&
					cursor.getLong(column) > BackupFormat.maxFileBytes
				) {
					throw BackupFileException(BackupFileReason.TooLarge)
				}
			}
			return openInputStream(uri)?.use { input ->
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
				out.toByteArray()
			} ?: throw BackupFileException(BackupFileReason.Unreadable)
		} catch (e: BackupFileException) {
			throw e
		} catch (e: Exception) {
			throw BackupFileException(BackupFileReason.Unreadable)
		}
	}
}

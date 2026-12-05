package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.window.LocalUIViewController
import eu.depau.loak.domain.backup.BackupFormat
import eu.depau.loak.util.IoDispatcher
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.Buffer
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberBackupFiles(): BackupFiles {
	val presenter = LocalUIViewController.current
	return remember(presenter) { IosBackupFiles(presenter) }
}

/**
 * The document picker: the Files app for opening, the export panel for saving. One at a time.
 *
 * Saving copies the bytes to a uniquely named temporary file first — a name the user may repeat
 * in the export panel must never collide with one already in the temp directory — and deletes it
 * however the pick ends. The picker holds its delegate weakly, so it is kept here until then.
 */
@OptIn(ExperimentalForeignApi::class)
private class IosBackupFiles(private val presenter: UIViewController) : BackupFiles {
	private val gate = Mutex()

	override suspend fun open(): ByteArray? = gate.withLock {
		val url = pick() ?: return@withLock null
		withContext(IoDispatcher) { readBounded(url) }
	}

	override suspend fun save(fileName: String, bytes: ByteArray): Boolean = gate.withLock {
		val directory = Path(NSTemporaryDirectory(), NSProcessInfo.processInfo.globallyUniqueString)
		val path = Path(directory, fileName.substringAfterLast('/'))
		try {
			withContext(IoDispatcher) {
				SystemFileSystem.createDirectories(directory)
				SystemFileSystem.sink(path).buffered().use { it.write(bytes) }
			}
			pick(exporting = NSURL.fileURLWithPath(path.toString())) != null
		} finally {
			withContext(NonCancellable + IoDispatcher) {
				SystemFileSystem.delete(path, mustExist = false)
				SystemFileSystem.delete(directory, mustExist = false)
			}
		}
	}

	private suspend fun pick(exporting: NSURL? = null): NSURL? {
		val picked = CompletableDeferred<List<NSURL>?>()
		val delegate = PickerDelegate { picked.complete(it) }
		var picker: UIDocumentPickerViewController? = null
		try {
			withContext(Dispatchers.Main) {
				val dialog = if (exporting != null) {
					UIDocumentPickerViewController(forExportingURLs = listOf(exporting), asCopy = true)
				} else {
					UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = false)
				}
				picker = dialog
				dialog.delegate = delegate
				presenter.presentViewController(dialog, animated = true, completion = null)
			}
			return picked.await()?.firstOrNull()
		} finally {
			picker?.let { dialog ->
				withContext(NonCancellable + Dispatchers.Main) {
					if (dialog.delegate === delegate) dialog.delegate = null
					if (!picked.isCompleted) dialog.dismissViewControllerAnimated(true, completion = null)
				}
			}
		}
	}

	private fun readBounded(url: NSURL): ByteArray {
		val scoped = url.startAccessingSecurityScopedResource()
		try {
			val path = url.path ?: throw BackupFileException(BackupFileReason.Unreadable)
			val buffer = Buffer()
			SystemFileSystem.source(Path(path)).use { source ->
				while (source.readAtMostTo(buffer, 8192L) != -1L) {
					if (buffer.size > BackupFormat.maxFileBytes) {
						throw BackupFileException(BackupFileReason.TooLarge)
					}
				}
			}
			return buffer.readByteArray()
		} finally {
			if (scoped) url.stopAccessingSecurityScopedResource()
		}
	}
}

private class PickerDelegate(private val onPicked: (List<NSURL>?) -> Unit) :
	NSObject(), UIDocumentPickerDelegateProtocol {

	override fun documentPicker(picker: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
		onPicked(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
	}

	override fun documentPickerWasCancelled(picker: UIDocumentPickerViewController) {
		onPicked(null)
	}

}

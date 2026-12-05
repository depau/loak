package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.window.LocalUIViewController
import eu.depau.loak.domain.backup.BackupFormat
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.toByteArray
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject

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
private class IosBackupFiles(private val presenter: UIViewController) : BackupFiles {
	private val gate = Mutex()

	override suspend fun open(): ByteArray? = gate.withLock {
		val url = pick(opening = true) ?: return@withLock null
		readBounded(url)
	}

	override suspend fun save(fileName: String, bytes: ByteArray): Boolean = gate.withLock {
		val temporary = writeTemporary(fileName, bytes)
		try {
			pick(exporting = temporary) != null
		} finally {
			NSFileManager.defaultManager.removeItemAtURL(temporary, null)
		}
	}

	private suspend fun pick(opening: Boolean = false, exporting: NSURL? = null): NSURL? {
		val picked = CompletableDeferred<List<NSURL>?>()
		var delegate: PickerDelegate? = null
		var picker: UIDocumentPickerViewController? = null
		try {
			withContext(Dispatchers.Main) {
				val toPresent = if (exporting != null) {
					UIDocumentPickerViewController(forExportingURLs = listOf(exporting), asCopy = true)
				} else {
					UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTType.item), asCopy = true)
				}
				delegate = PickerDelegate { picked.complete(it) }
				toPresent.delegate = delegate
				presenter.presentViewController(toPresent, animated = true, completion = null)
				picker = toPresent
			}
			return picked.await().firstOrNull()
		} finally {
			// cancelled while the picker was up: stop waiting and take it down; when the
			// user had already picked, dismissing what is no longer presented does nothing
			picked.complete(null)
			val toDismiss = picker
			if (toDismiss != null) {
				withContext(Dispatchers.Main) {
					toDismiss.dismissViewControllerAnimated(true, completion = null)
				}
			}
		}
	}

	private fun writeTemporary(fileName: String, bytes: ByteArray): NSURL {
		val name = fileName.substringAfterLast('/')
			.ifEmpty { "backup.loakbackup" }
			.let { "$it-${NSProcessInfo.processInfo.globallyUniqueString}" }
		val url = NSFileManager.defaultManager.temporaryDirectory
			.URLByAppendingPathComponent(name)
			?: throw BackupFileException(BackupFileReason.Unwritable)
		val data = if (bytes.isEmpty()) {
			NSData()
		} else {
			bytes.usePinned { pinned ->
				NSData.create(bytes = pinned.addressOf(0), length = bytes.size.toULong())
			}
		}
		if (!NSFileManager.defaultManager.createFileAtPath(url.path ?: "", contents = data, attributes = null)) {
			throw BackupFileException(BackupFileReason.Unwritable)
		}
		return url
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

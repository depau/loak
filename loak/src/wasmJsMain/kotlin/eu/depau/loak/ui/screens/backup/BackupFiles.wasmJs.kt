package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import eu.depau.loak.domain.backup.BackupFormat
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt8Array
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.url.Blob
import org.w3c.dom.url.BlobPropertyBag
import org.w3c.dom.url.URL
import org.w3c.files.File
import org.w3c.files.FileReader
import kotlin.js.JsAny
import kotlin.js.JsArray

@OptIn(ExperimentalWasmJsInterop::class)
private fun <T : JsAny?> jsArray(): JsArray<T> = JsArray()

@Composable
internal actual fun rememberBackupFiles(): BackupFiles = remember { WasmBackupFiles() }

/** A hidden file input to open with, a Blob download to save with; one at a time. */
private class WasmBackupFiles : BackupFiles {
	private val gate = Mutex()

	override suspend fun open(): ByteArray? = gate.withLock {
		val picked = CompletableDeferred<File?>()
		val input = document.createElement("input") as HTMLInputElement
		input.type = "file"
		input.style.display = "none"
		// the browser fires `cancel` when the picker is dismissed empty
		input.onchange = {
			val file = input.files?.get(0)
			picked.complete(file)
		}
		input.addEventListener("cancel") { picked.complete(null) }
		document.body?.appendChild(input)
		try {
			// clicking still rides the user's activation from the button that started this
			input.click()
			picked.await()?.let(::readBounded)
		} finally {
			// the temporary input goes away however the wait ends, cancelled included
			input.remove()
		}
	}

	override suspend fun save(fileName: String, bytes: ByteArray): Boolean = gate.withLock {
		@OptIn(ExperimentalWasmJsInterop::class)
		val parts: JsArray<JsAny?> = jsArray()
		parts[0] = bytes.toInt8Array()
		val blob = Blob(parts, BlobPropertyBag(type = "application/octet-stream"))
		val url = URL.createObjectURL(blob)
		val anchor = document.createElement("a") as HTMLAnchorElement
		anchor.href = url
		anchor.download = fileName.substringAfterLast('/')
		anchor.style.display = "none"
		document.body?.appendChild(anchor)
		anchor.click()
		anchor.remove()
		// revoking at once can race the download; a moment later is safe
		window.setTimeout({ URL.revokeObjectURL(url) }, 1000)
		true
	}

	private suspend fun readBounded(file: File): ByteArray {
		if (file.size.toDouble() > BackupFormat.maxFileBytes) {
			throw BackupFileException(BackupFileReason.TooLarge)
		}
		val buffer = CompletableDeferred<ArrayBuffer?>()
		val reader = FileReader()
		reader.onload = { buffer.complete(reader.result as? ArrayBuffer) }
		reader.onerror = { buffer.complete(null) }
		reader.readAsArrayBuffer(file)
		try {
			val array = buffer.await() ?: throw BackupFileException(BackupFileReason.Unreadable)
			return Int8Array(array).toByteArray()
		} finally {
			// a cancelled read leaves nothing pending: the reader is stopped and released
			reader.abort()
		}
	}
}

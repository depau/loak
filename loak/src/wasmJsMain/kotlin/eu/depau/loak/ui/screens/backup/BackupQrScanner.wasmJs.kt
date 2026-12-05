@file:OptIn(ExperimentalWasmJsInterop::class)

package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay

/** Side of the square frame cut from the camera and handed to the decoder, in pixels. */
private const val FRAME_SIZE = 640

/** How long to wait between frames; the decoder is the slow part, the camera runs on its own. */
private const val FRAME_INTERVAL = 100L

/**
 * Web: the browser's camera, decoded on the page with jsQR (npm `jsqr`, no network). Null where
 * the browser exposes no camera at all (`navigator.mediaDevices` missing, e.g. an insecure
 * origin): the QR is still shown there, and restoring goes through the file.
 */
@Composable
internal actual fun rememberBackupQrScanner(): BackupQrScanner? =
	remember { if (webCameraAvailable()) WebBackupQrScanner() else null }

private class WebBackupQrScanner : BackupQrScanner {
	override suspend fun scan(): String? {
		val scanner = openWebScanner(FRAME_SIZE)
		try {
			while (true) {
				if (webScannerDone(scanner)) return null
				val frame = grabFrame(scanner, FRAME_SIZE)
				if (frame != null) {
					val code = jsQR(frame, FRAME_SIZE, FRAME_SIZE)?.let { qrText(it) }
					if (code != null) return code
				}
				delay(FRAME_INTERVAL)
			}
		} finally {
			closeWebScanner(scanner)
		}
	}
}

/** `getImageData().data`, the `Uint8ClampedArray` jsQR takes; kept opaque here. */
private external interface FrameData

@JsModule("jsqr")
@JsName("default")
private external fun jsQR(data: FrameData, width: Int, height: Int): JsAny?

@JsFun("() => !!navigator.mediaDevices?.getUserMedia")
private external fun webCameraAvailable(): Boolean

@JsFun("(result) => result.data ?? null")
private external fun qrText(result: JsAny): String?

@JsFun(
	"""(size) => {
	const overlay = document.createElement('div');
	overlay.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#000';
	const video = document.createElement('video');
	video.setAttribute('playsinline', '');
	video.muted = true;
	video.style.cssText = 'width:100%;height:100%;object-fit:cover';
	const close = document.createElement('button');
	close.textContent = '\u2715';
	close.setAttribute('aria-label', 'Close');
	close.style.cssText =
		'position:absolute;top:16px;right:16px;width:44px;height:44px;border:0;border-radius:22px;' +
		'background:rgba(0,0,0,.6);color:#fff;font-size:18px';
	const canvas = document.createElement('canvas');
	canvas.width = size;
	canvas.height = size;
	const scanner = {
		overlay, video, canvas,
		context: canvas.getContext('2d', { willReadFrequently: true }),
		stream: null,
		done: false
	};
	close.addEventListener('click', () => { scanner.done = true; });
	overlay.append(video, close);
	document.body.append(overlay);
	if (scanner.context) {
		navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } })
			.then((stream) => {
				if (scanner.done) {
					stream.getTracks().forEach((track) => track.stop());
					return;
				}
				scanner.stream = stream;
				video.srcObject = stream;
				return video.play();
			})
			.catch(() => { scanner.done = true; });
	} else scanner.done = true;
	return scanner;
}"""
)
private external fun openWebScanner(size: Int): JsAny

/** True once the user closed the camera or the browser refused it. */
@JsFun("(scanner) => scanner.done")
private external fun webScannerDone(scanner: JsAny): Boolean

@JsFun(
	"""(scanner, size) => {
	const { video, canvas, context } = scanner;
	if (!scanner.stream || video.readyState < 2) return null;
	const side = Math.min(video.videoWidth, video.videoHeight);
	if (!side) return null;
	context.drawImage(
		video,
		(video.videoWidth - side) / 2, (video.videoHeight - side) / 2, side, side,
		0, 0, size, size
	);
	return context.getImageData(0, 0, size, size).data;
}"""
)
private external fun grabFrame(scanner: JsAny, size: Int): FrameData?

@JsFun(
	"""(scanner) => {
	scanner.done = true;
	scanner.stream?.getTracks().forEach((track) => track.stop());
	scanner.video.srcObject = null;
	scanner.overlay.remove();
}"""
)
private external fun closeWebScanner(scanner: JsAny)

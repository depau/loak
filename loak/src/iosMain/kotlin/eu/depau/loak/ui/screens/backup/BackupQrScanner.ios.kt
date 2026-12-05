@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSSelectorFromString
import platform.UIKit.UIApplication
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeClose
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import kotlin.coroutines.resume

/** iOS: AVFoundation's own QR reader; the frames never leave the device. */
@Composable
internal actual fun rememberBackupQrScanner(): BackupQrScanner? = remember { IosBackupQrScanner() }

private class IosBackupQrScanner : BackupQrScanner {
	override suspend fun scan(): String? {
		if (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) !=
			AVAuthorizationStatusAuthorized
		) {
			val granted = suspendCancellableCoroutine<Boolean> { continuation ->
				AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { continuation.resume(it) }
			}
			if (!granted) return null
		}
		return withContext(Dispatchers.Main) {
			suspendCancellableCoroutine { continuation ->
				val presenter = topViewController()
				if (presenter == null) {
					continuation.resume(null)
				} else {
					val scanner = QrScannerViewController { text ->
						if (continuation.isActive) continuation.resume(text)
					}
					continuation.invokeOnCancellation {
						dispatch_async(dispatch_get_main_queue()) { scanner.cancel() }
					}
					presenter.presentViewController(scanner, true, null)
				}
			}
		}
	}
}

private fun topViewController(): UIViewController? {
	val window = UIApplication.sharedApplication.connectedScenes
		.filterIsInstance<UIWindowScene>()
		.flatMap { it.windows }
		.filterIsInstance<UIWindow>()
		.firstOrNull { it.isKeyWindow() }
		?: return null
	var controller = window.rootViewController
	while (controller?.presentedViewController != null) {
		controller = controller.presentedViewController
	}
	return controller
}

/**
 * The camera, shown modally: the sheet's own swipe-down and its close button both cancel, and
 * the first QR code read ends it. [onResult] runs once, with null for a cancelled scan.
 */
private class QrScannerViewController(private val onResult: (String?) -> Unit) :
	UIViewController(nibName = null, bundle = null) {

	private val session = AVCaptureSession()
	private val sessionQueue = dispatch_queue_create("loak.qr-camera", null)
	private var preview: AVCaptureVideoPreviewLayer? = null
	private var delegate: QrCodeDelegate? = null
	private var usable = false
	private var finished = false

	override fun viewDidLoad() {
		super.viewDidLoad()
		view.backgroundColor = UIColor.blackColor

		val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
		val input = device?.let { AVCaptureDeviceInput.deviceInputWithDevice(it, null) }
		if (input == null || !session.canAddInput(input)) return
		session.addInput(input)

		val output = AVCaptureMetadataOutput()
		if (!session.canAddOutput(output)) return
		session.addOutput(output)
		if (AVMetadataObjectTypeQRCode !in output.availableMetadataObjectTypes) return
		val delegate = QrCodeDelegate { text -> finish(text) }
		this.delegate = delegate // the output holds its delegate weakly
		output.setMetadataObjectsDelegate(delegate, dispatch_get_main_queue())
		output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)

		val layer = AVCaptureVideoPreviewLayer(session = session)
		layer.videoGravity = AVLayerVideoGravityResizeAspectFill
		view.layer.addSublayer(layer)
		preview = layer

		val close = UIButton.buttonWithType(UIButtonTypeClose)
		close.setFrame(CGRectMake(16.0, 56.0, 44.0, 44.0))
		close.addTarget(this, NSSelectorFromString("closeTapped:"), UIControlEventTouchUpInside)
		view.addSubview(close)

		usable = true
	}

	override fun viewDidAppear(animated: Boolean) {
		super.viewDidAppear(animated)
		if (!usable) finish(null)
		else if (!finished) dispatch_async(sessionQueue) { session.startRunning() }
	}

	override fun viewDidLayoutSubviews() {
		super.viewDidLayoutSubviews()
		preview?.frame = view.bounds
	}

	override fun viewDidDisappear(animated: Boolean) {
		super.viewDidDisappear(animated)
		finish(null) // dismissed by the user
	}

	@ObjCAction
	fun closeTapped(sender: NSObject?) = finish(null)

	fun cancel() = finish(null)

	private fun finish(text: String?) {
		if (finished) return
		finished = true
		if (usable) dispatch_async(sessionQueue) { session.stopRunning() }
		onResult(text)
		dismissViewControllerAnimated(true, null)
	}
}

private class QrCodeDelegate(private val onCode: (String) -> Unit) : NSObject(),
	AVCaptureMetadataOutputObjectsDelegateProtocol {

	override fun captureOutput(
		output: AVCaptureOutput,
		didOutputMetadataObjects: List<*>,
		fromConnection: AVCaptureConnection
	) {
		val code = didOutputMetadataObjects.firstOrNull() as? AVMetadataMachineReadableCodeObject
		code?.stringValue?.let(onCode)
	}
}

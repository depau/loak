package eu.depau.loak.ui.screens.backup

import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Android: ZXing's capture activity, which asks for the camera permission itself and decodes on
 * the device. Its result is the scanned text, which nothing here opens.
 */
@Composable
internal actual fun rememberBackupQrScanner(): BackupQrScanner? {
	val activity = LocalActivity.current ?: return null
	if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) return null
	val pending = remember { PendingScan() }
	val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
		pending.result?.complete(result.contents)
		pending.result = null
	}
	return remember(activity, launcher) { AndroidBackupQrScanner(launcher, pending) }
}

private class PendingScan {
	var result: CompletableDeferred<String?>? = null
}

private class AndroidBackupQrScanner(
	private val launcher: ActivityResultLauncher<ScanOptions>,
	private val pending: PendingScan,
) : BackupQrScanner {
	override suspend fun scan(): String? = withContext(Dispatchers.Main.immediate) {
		val result = CompletableDeferred<String?>()
		pending.result = result
		try {
			launcher.launch(
				ScanOptions()
					.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
					.setOrientationLocked(false)
			)
			result.await()
		} catch (_: ActivityNotFoundException) {
			null
		} catch (_: SecurityException) {
			null
		} finally {
			if (pending.result === result) pending.result = null
		}
	}
}

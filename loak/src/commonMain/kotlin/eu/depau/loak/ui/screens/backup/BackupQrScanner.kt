package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable

/** A camera that reads one QR code; every platform decodes on the device, nothing is uploaded. */
internal interface BackupQrScanner {
	/**
	 * Shows the camera and returns the scanned payload, or null when the user cancels or the
	 * camera cannot be used (none, or permission refused). What it reads is returned as text:
	 * it is never treated as a link, and never opened.
	 */
	suspend fun scan(): String?
}

/**
 * This platform's QR scanner, or null where it has none: the QR is still shown there, and
 * restoring goes through the file instead.
 */
@Composable
internal expect fun rememberBackupQrScanner(): BackupQrScanner?

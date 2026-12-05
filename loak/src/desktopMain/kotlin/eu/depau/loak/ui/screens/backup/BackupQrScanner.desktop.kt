package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable

/** Desktop has no camera scanner: the QR is still shown, and restoring goes through the file. */
@Composable
internal actual fun rememberBackupQrScanner(): BackupQrScanner? = null

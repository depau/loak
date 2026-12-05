package eu.depau.loak

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import eu.depau.loak.ui.screens.backup.readBackupLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/** A restore link iOS opened Lo'ak with, until the app reads it. */
private val backupLinks = MutableStateFlow<String?>(null)

/** SwiftUI's `onOpenURL`: a backup QR code the Camera app read, to open on Review. */
@Suppress("unused")
fun openBackupLink(link: String) {
	backupLinks.value = link
}

@Suppress("FunctionName", "unused")
fun MainViewController() = ComposeUIViewController {
	App { actions ->
		LaunchedEffect(Unit) {
			backupLinks.filterNotNull().collect { link ->
				backupLinks.value = null
				if (readBackupLink(link)) actions.reviewBackup()
			}
		}
	}
}

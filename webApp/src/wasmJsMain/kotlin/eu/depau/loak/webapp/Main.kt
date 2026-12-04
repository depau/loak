package eu.depau.loak.webapp

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import eu.depau.loak.App
import eu.depau.loak.di.initKoin
import eu.depau.loak.di.initializeWebSentry
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.ui.navigation.BrowserHistory
import eu.depau.loak.util.startWebUpdateChecker

/**
 * Web (Kotlin/Wasm) entry point. Boots Koin (context-free: no android context)
 * and mounts the shared Compose [App] into the #root viewport (rendered on the
 * HTML canvas managed by [ComposeViewport]).
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
	val koin = initKoin()
	initializeWebSentry()
	// a tab keeps running the build it loaded; offer a reload once a newer one is deployed
	startWebUpdateChecker(koin.koin.get<SnackBarManager>())
	ComposeViewport(viewportContainerId = "root") {
		App { BrowserHistory(it) }
	}
}

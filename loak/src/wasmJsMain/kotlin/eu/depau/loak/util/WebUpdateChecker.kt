@file:OptIn(ExperimentalWasmJsInterop::class)

package eu.depau.loak.util

import eu.depau.loak.di.SENTRY_BUILD_COMMIT
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.domain.models.snackbars.PlayerEvent
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_reload
import eu.depau.loak.generated.resources.info_web_update_available
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.hours

private const val TAG = "WebUpdate"

/**
 * Notices a newer deployment while the page stays open: a tab keeps running the build it
 * loaded until it reloads, so compare the commit baked into the binary with the one the
 * current deployment serves in `version.json` (written next to index.html by the build from
 * the same values) and offer a reload. Checks when the tab becomes visible and hourly while
 * it is open. A failed fetch is silent: it only means the check couldn't run, not a bug.
 */
fun startWebUpdateChecker(snackBarManager: SnackBarManager) {
	// a local dev build has no commit to compare against
	if (SENTRY_BUILD_COMMIT == "unknown") return
	// the deployment's own directory, so it works at web.loak.app, web-nightly.loak.app and
	// under any path; page navigation never changes it (BrowserHistory only updates state)
	val href = window.location.href.substringBefore('#').substringBefore('?')
	val versionJsonUrl = href.substringBeforeLast('/', missingDelimiterValue = href) + "/version.json"
	val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
	var checking = false
	var noticeShown = false

	fun check() {
		if (checking) return
		checking = true
		fetchDeployedCommit(versionJsonUrl) { commit ->
			checking = false
			when {
				commit.isEmpty() -> Logger.i(TAG, "No version.json to compare against")
				commit == SENTRY_BUILD_COMMIT -> Unit
				noticeShown -> Unit
				else -> {
					noticeShown = true
					snackBarManager.notify(
						PlayerEvent(
							resource = Res.string.info_web_update_available,
							action = Res.string.action_reload,
							onAction = { window.location.reload() },
							// dismissed (or replaced by another snackbar): a later check may offer it again
							onDismiss = { noticeShown = false },
							persistent = true,
							dismissible = true
						)
					)
				}
			}
		}
	}

	onBecomeVisible(::check)
	scope.launch {
		while (true) {
			delay(1.hours)
			check()
		}
	}
}

@JsFun(
	"""(onVisible) => document.addEventListener('visibilitychange', () => {
	if (document.visibilityState === 'visible') onVisible();
})"""
)
private external fun onBecomeVisible(onVisible: () -> Unit)

/** Calls [onCommit] with the deployed commit, or "" when there is no version.json to read. */
@JsFun(
	"""(url, onCommit) => {
	const load = async () => {
		try {
			// the query busts caches that ignore the no-store fetch option (Cloudflare's edge)
			const response = await fetch(url + '?ts=' + Date.now(), { cache: 'no-store' });
			if (!response.ok) { onCommit(''); return; }
			const body = await response.json();
			onCommit(body && typeof body.commit === 'string' ? body.commit : '');
		} catch (e) {
			onCommit('');
		}
	};
	load();
}"""
)
private external fun fetchDeployedCommit(url: String, onCommit: (String) -> Unit)

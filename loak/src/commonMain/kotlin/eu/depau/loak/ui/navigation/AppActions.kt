package eu.depau.loak.ui.navigation

import androidx.navigation3.runtime.NavKey
import androidx.navigationevent.DirectNavigationEventInput
import eu.depau.loak.domain.models.DomainAlbumListType
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.components.sheets.FeedbackController
import eu.depau.loak.ui.components.layouts.refreshSlots

/**
 * What the keyboard shortcuts and the desktop menu bar do, in one place. The `can…` and
 * player state reads are snapshot state, so a menu built from them follows along.
 */
class AppActions(
	private val backStack: MutableList<NavKey>,
	/** Esc, the mouse's back button and the trackpad's back swipe: one path for all of them. */
	val backInput: DirectNavigationEventInput,
	private val forwardHistory: ForwardHistory,
	private val player: MediaPlayerViewModel,
	/** Past the login screen: the screens below exist. */
	val inApp: Boolean,
	private val feedbackController: FeedbackController,
) {
	val playerState get() = player.uiState

	/** Page stack for the browser's history; transient sheets are not history entries. */
	val pages get() = backStack.filterNot(::isOverlay)

	fun restorePages(pages: List<NavKey>) {
		backStack.clear()
		backStack.addAll(pages)
	}

	val canRefresh get() = refreshSlots.any { it.refresh != null }
	fun refresh() {
		refreshSlots.lastOrNull { it.refresh != null }?.refresh?.invoke()
	}

	val canGoBack get() = backStack.size > 1
	/** The same path as Esc and the system back gesture, so sheets and screens can intercept it. */
	fun back() {
		val handled = runCatching { backInput.backCompleted() }.isSuccess
		if (!handled && canGoBack) {
			backStack.removeLastOrNull()
		}
	}

	val canGoForward get() = forwardHistory.canGoForward
	fun forward() = forwardHistory.forward(backStack)

	/** The Recently added album list, as the single screen: the "new albums" notification. */
	fun recentlyAdded() {
		backStack.clear()
		backStack.add(Screen.Home())
		backStack.add(Screen.AlbumList(nested = true, listType = DomainAlbumListType.Newest))
	}

	/** Review of the backup a restore link put in the session (see `readBackupLink`). */
	fun reviewBackup() {
		if (Screen.Backup.Review !in backStack) backStack.add(Screen.Backup.Review)
	}

	fun search() {
		if (backStack.lastOrNull() !is Screen.Search) backStack.add(Screen.Search(nested = true))
	}

	fun settings() {
		if (backStack.lastOrNull() !is Screen.Settings) backStack.add(Screen.Settings.Root)
	}

	/** Settings as the tab the user is in, as the navigation rail's Settings opens it. */
	fun settingsTab() {
		backStack.clear()
		backStack.add(Screen.Settings.Root)
	}

	fun about() {
		settings()
		if (backStack.lastOrNull() != Screen.Settings.About) backStack.add(Screen.Settings.About)
	}

	val canSendFeedback get() = inApp && feedbackController.available
	fun feedback() = feedbackController.open()

	fun playPause() = if (player.uiState.value.isPaused) player.resume() else player.pause()
	fun play() = player.resume()
	fun pause() = player.pause()
	fun next() = player.next()
	fun previous() = player.previous()
}

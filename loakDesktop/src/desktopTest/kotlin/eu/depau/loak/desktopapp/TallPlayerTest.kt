@file:OptIn(ExperimentalTestApi::class)

package eu.depau.loak.desktopapp

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import eu.depau.loak.uitest.await
import eu.depau.loak.uitest.click
import eu.depau.loak.uitest.description
import eu.depau.loak.uitest.logIn
import eu.depau.loak.uitest.openPlayer
import eu.depau.loak.uitest.openTab
import eu.depau.loak.uitest.pauseIfPlaying
import eu.depau.loak.uitest.tab
import eu.depau.loak.uitest.waitFor
import org.junit.Rule
import org.junit.rules.TestName
import org.junit.rules.Timeout
import kotlin.test.Test

/**
 * The player in a tall window, a tablet in portrait: Up next floats over its lower third without
 * being raised, lowers to its tabs from the top bar, and comes back.
 */
class TallPlayerTest {
	@get:Rule
	val name = TestName()

	@get:Rule
	val timeout: Timeout = Timeout.seconds(180)

	@Test
	fun queueRestsInTheLowerThirdAndHides() = runDesktopApp(800, 1280, "TallPlayerTest.${name.methodName}") {
		logIn()
		openTab("Library")
		click("Albums")
		click("First Light")
		click("Morning Static")
		openPlayer("Morning Static")
		pauseIfPlaying()
		awaitTabsAt("in the lower third") { it in .55f..0.8f }
		click(description("Hide queue"))
		awaitTabsAt("down at the bottom") { it > .9f }
		click(description("Show queue"))
		awaitTabsAt("back in the lower third") { it in .55f..0.8f }
	}

	/** Waits for the sheet's tabs to sit where [at] (their top, as a share of the window's height) holds. */
	private suspend fun ComposeUiTest.awaitTabsAt(where: String, at: (Float) -> Boolean) {
		val upNext = waitFor(tab("Up next"))
		val height = onRoot().fetchSemanticsNode().size.height
		var top = 0f
		await({ "The Up next tabs never came to rest $where (last at ${top * 100} % of the window)" }) {
			top = upNext.fetchSemanticsNode().boundsInRoot.top / height
			at(top)
		}
	}
}

package eu.depau.loak.domain.history

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** How a remote source's page and this device's unsent plays come together, page by page. */
class HistoryPageTest {
	private fun listens(vararg at: Long) = at.map { RemoteListen("T$it", "A", it) to null }
	private fun pending(vararg at: Long) = at.map { HistoryListen(it, null, "P$it") }

	@Test
	fun aFullPageEndsAtItsOldestListenAndKeepsOlderPlaysForTheNext() {
		val page = remotePage(listens(90, 80, 70), pending(85, 60), before = 100, limit = 3)
		assertEquals(listOf(90L, 85, 80, 70), page.listens.map { it.at })
		assertEquals(70L, page.next)
		// the next page takes the play the first one left out
		val next = remotePage(listens(50), pending(85, 60), before = 70, limit = 3)
		assertEquals(listOf(60L, 50), next.listens.map { it.at })
		assertNull(next.next)
	}

	@Test
	fun theLastPageTakesEveryOlderPlay() {
		val page = remotePage(listens(90), pending(95, 10), before = 100, limit = 3)
		assertEquals(listOf(95L, 90, 10), page.listens.map { it.at })
		assertNull(page.next)
	}

	@Test
	fun aListenOnThePageBoundaryIsNotShownTwice() {
		// Koito's `to` includes its end: it answers with the listen the last page ended on
		val page = remotePage(listens(70, 60, 50), emptyList(), before = 70, limit = 3)
		assertEquals(listOf(60L, 50), page.listens.map { it.at })
		assertEquals(50L, page.next)
	}
}

package eu.depau.loak.shared

import kotlin.test.Test
import kotlin.test.assertEquals

class FirstPlayableTest {
	// 1, 2 aren't downloaded; 3 is downloaded but explicit (skipped, not counted); 4 plays
	private val downloaded = setOf(3, 4)
	private val playable = setOf(4)

	private fun first(vararg upcoming: Int) =
		firstPlayable(upcoming.toList(), { it !in playable }, { it in downloaded })

	@Test
	fun skipsToTheFirstPlayableCountingTheSongsNotDownloaded() {
		assertEquals(4 to 2, first(1, 2, 3, 4, 1))
	}

	@Test
	fun nextPlayableIsNotASkip() {
		assertEquals(4 to 0, first(4, 1))
	}

	@Test
	fun noneLeftCountsEveryNotDownloadedSong() {
		assertEquals(null to 2, first(1, 3, 2))
		assertEquals(null to 0, first())
	}
}

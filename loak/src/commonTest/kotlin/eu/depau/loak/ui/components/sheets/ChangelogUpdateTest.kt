package eu.depau.loak.ui.components.sheets

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChangelogUpdateTest {
	@Test
	fun releasesCompareCalVerNumerically() {
		val latest = Release(tag = "v26.12.10")

		assertEquals(latest, selectUpdate("26.12.9", "release", "ignored", latest))
		assertEquals(latest, selectUpdate("26.9.3", "release", "ignored", latest))
		assertNull(selectUpdate("26.12.10", "release", "ignored", latest))
		assertNull(selectUpdate("27.1.0", "release", "ignored", latest))
	}

	@Test
	fun nightliesUseThePublishedCommit() {
		val nightly = Release(tag = "nightly", targetCommit = "abcdef1234567890")

		assertNull(selectUpdate("ignored", "nightly", "abcdef12", nightly))
		assertEquals(nightly, selectUpdate("ignored", "nightly", "12345678", nightly))
	}

	@Test
	fun devBuildsNeverOfferUpdates() {
		assertNull(selectUpdate("1.0.0", "dev", "ignored", Release(tag = "v26.12.0")))
	}
}

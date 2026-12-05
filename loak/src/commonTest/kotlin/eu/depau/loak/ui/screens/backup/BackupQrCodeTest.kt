package eu.depau.loak.ui.screens.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupQrCodeTest {
	@Test
	fun emptyTextHasNoModules() {
		assertNull(qrModules(""))
	}

	@Test
	fun shortTextIsAVersionOneMatrixWithItsFinderPatterns() {
		val modules = qrModules("HELLO WORLD")!!
		assertEquals(21, modules.size) // version 1: 4 * 1 + 17
		assertTrue(modules.all { it.size == modules.size })
		// the corners of the three finder patterns are dark
		assertTrue(modules[0][0] && modules[0][6] && modules[6][0] && modules[6][6])
		assertTrue(modules[0][20] && modules[6][20])
		assertTrue(modules[20][0] && modules[20][6])
	}

	@Test
	fun longTextStillFits() {
		val modules = qrModules("y".repeat(2000))!!
		assertTrue(modules.size in 21..177)
		assertTrue(modules.all { it.size == modules.size })
	}

	@Test
	fun textTooLongForAnyQrCodeHasNoModules() {
		assertNull(qrModules("x".repeat(4000)))
	}
}

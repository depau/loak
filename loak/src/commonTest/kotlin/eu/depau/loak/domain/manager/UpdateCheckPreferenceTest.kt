package eu.depau.loak.domain.manager

import eu.depau.loak.domain.history.InMemorySettings
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateCheckPreferenceTest {
	@Test
	fun installerOnlyChangesUnsetDefault() {
		val settings = InMemorySettings()
		assertFalse(PreferenceManager(settings, checkForUpdatesByDefault = false).checkForUpdates)
		assertTrue(PreferenceManager(settings, checkForUpdatesByDefault = true).checkForUpdates)

		PreferenceManager(settings, checkForUpdatesByDefault = false).checkForUpdates = true
		assertTrue(PreferenceManager(settings, checkForUpdatesByDefault = false).checkForUpdates)
		assertTrue(PreferenceManager(settings, checkForUpdatesByDefault = true).checkForUpdates)

		PreferenceManager(settings, checkForUpdatesByDefault = true).checkForUpdates = false
		assertFalse(PreferenceManager(settings, checkForUpdatesByDefault = true).checkForUpdates)
		assertFalse(PreferenceManager(settings, checkForUpdatesByDefault = false).checkForUpdates)
	}
}

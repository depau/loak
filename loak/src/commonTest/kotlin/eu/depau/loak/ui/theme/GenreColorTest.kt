package eu.depau.loak.ui.theme

import dev.zt64.compose.pipette.HsvColor
import eu.depau.loak.domain.repositories.SoundMapPoint
import eu.depau.loak.ui.screens.explore.soundMapStyles
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class GenreColorTest {

	@Test
	fun knownFamiliesGetTheirHue() {
		assertEquals(HsvColor(355f, 0.62f, 0.82f).toColor(), genreColor("Rock"))
		assertEquals(genreColor("Rock"), genreColor("Punk"))
		assertNotEquals(genreColor("Rock"), genreColor("Jazz"))
	}

	@Test
	fun matchingIsWhitespaceAndCaseInsensitive() {
		assertEquals(genreColor("Hip-Hop"), genreColor("hip hop"))
		assertEquals(genreColor("R&B"), genreColor("Soul"))
	}

	@Test
	fun theSoundMapLegendHasEightDistinctColours() {
		assertEquals(8, soundMapGenres.map { genreColor(it.first) }.toSet().size)
	}

	@Test
	fun unknownGenresKeepTheirHashHue() {
		assertEquals(
			HsvColor(abs("Zydeco".hashCode().toLong() % 360).toFloat(), 0.62f, 0.82f).toColor(),
			genreColor("Zydeco")
		)
	}

	@Test
	fun theMapUsesTheSameColoursAsTheChips() {
		val point = SoundMapPoint("a", 0f, 0f, "rock", "", "")
		assertEquals(genreColor("Rock"), soundMapStyles(listOf(point)).first().color)
	}
}

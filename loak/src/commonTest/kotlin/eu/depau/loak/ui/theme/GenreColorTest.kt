package eu.depau.loak.ui.theme

import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import eu.depau.loak.domain.repositories.SoundMapPoint
import eu.depau.loak.ui.screens.explore.soundMapStyles
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class GenreColorTest {

	private fun hct(hue: Double, chroma: Double = 50.0, tone: Double = 55.0) =
		Color(Hct.from(hue, chroma, tone).toInt())

	@Test
	fun knownFamiliesGetTheirHue() {
		assertEquals(hct(26.0, 60.0, 47.0), genreColor("Rock"))
		assertEquals(genreColor("Rock"), genreColor("Punk"))
		assertNotEquals(genreColor("Rock"), genreColor("Jazz"))
	}

	@Test
	fun matchingIsWhitespaceAndCaseInsensitive() {
		assertEquals(genreColor("Hip-Hop"), genreColor("hip hop"))
		assertEquals(genreColor("R&B"), genreColor("Soul"))
	}

	@Test
	fun qualifiersBeatTheNounsTheyQualify() {
		assertEquals(genreColor("Soul"), genreColor("Rhythm and Blues"))
		assertEquals(genreColor("Hip-Hop"), genreColor("Jazz Rap"))
		assertEquals(genreColor("Dance"), genreColor("Industrial Techno"))
		assertEquals(genreColor("Rock"), genreColor("Industrial"))
	}

	@Test
	fun aMultiGenreTagKeepsItsOwnOrder() {
		assertNotEquals(genreColor("Pop, Rock"), genreColor("Rock, Pop"))
		assertEquals(genreColor("Pop"), genreColor("Pop, Rock"))
		assertEquals(genreColor("Rock"), genreColor("Rock / Pop"))
	}

	@Test
	fun theSoundMapLegendHasEightDistinctColours() {
		assertEquals(8, soundMapGenres.map { genreColor(it.first) }.toSet().size)
	}

	@Test
	fun unknownGenresKeepTheirHashHue() {
		val hue = abs("zydeco".hashCode().toLong() % 360).toDouble()
		assertEquals(Color(Hct.from(hue, 16.0, 55.0).toInt()), genreColor("Zydeco"))
	}

	@Test
	fun theMapUsesTheSameColoursAsTheChips() {
		val point = SoundMapPoint("a", 0f, 0f, "rock", "", "")
		assertEquals(genreColor("Rock"), soundMapStyles(listOf(point)).first().color)
	}
}

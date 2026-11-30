package eu.depau.loak.ui.theme

import androidx.compose.ui.graphics.Color
import dev.zt64.compose.pipette.HsvColor
import kotlin.math.abs

/** A family of genres sharing one hue, in the sound map's order of preference. */
private class Family(val hue: Float, vararg words: String) {
	val words = words.toList()
}

// First family with a word found in the name wins. Adjacent hues are musically similar.
private val families = listOf(
	Family(355f, "rock", "punk", "metal", "grunge", "shoegaze", "emo", "hardcore", "rockabilly", "metalcore", "post-rock"),
	Family(330f, "indie", "alternative", "lo-fi", "bedroom"),
	Family(315f, "pop", "disco", "synthwave", "synthpop", "k-pop", "kpop", "j-pop", "jpop", "bubblegum"),
	Family(285f, "r&b", "rnb", "soul", "funk", "motown", "neo-soul"),
	Family(240f, "electronic", "electronica", "idm", "ambient", "downtempo", "chillout", "trip hop", "trip-hop", "edm"),
	Family(205f, "dance", "house", "techno", "trance", "dubstep", "drum and bass", "drum & bass", "dnb", "jungle", "breakbeat", "garage", "club", "electro"),
	Family(190f, "classical", "orchestral", "opera", "baroque", "symphony", "chamber", "soundtrack", "score"),
	Family(140f, "folk", "country", "americana", "bluegrass", "singer-songwriter", "acoustic"),
	Family(120f, "world", "afrobeat", "afro", "tribal", "celtic"),
	Family(105f, "reggae", "ska", "dub", "dancehall", "calypso"),
	Family(60f, "gospel", "christian", "worship"),
	Family(45f, "jazz", "blues", "swing", "bebop", "big band", "ragtime", "boogie"),
	Family(25f, "hip-hop", "hip hop", "hiphop", "rap", "trap", "drill", "grime"),
	Family(5f, "latin", "salsa", "bossa nova", "samba", "reggaeton", "cumbia", "flamenco", "tango")
)

private const val SATURATION = 0.62f
private const val VALUE = 0.82f

/** AudioMuse-AI's top tags, as the sound map's legend shows them. */
val soundMapGenres = listOf(
	"electronic" to "Electronic", "pop" to "Pop", "rock" to "Rock", "dance" to "Dance",
	"jazz" to "Jazz", "hip-hop" to "Hip-hop", "indie" to "Indie", "rnb" to "R&B"
)

/**
 * A genre's colour: the hue of the first [families] word that appears in its name as a whole
 * word, or its own stable hue otherwise. One colour is the chip's dot, the sound map's dot,
 * the seed of the Genres window's card and the seed of the app while the genre is picked.
 */
fun genreColor(name: String): Color {
	val normalized = name.trim().lowercase()
	val hue = families.firstOrNull { family -> family.words.any { normalized.hasWord(it) } }?.hue
		?: abs(name.hashCode().toLong() % 360).toFloat()
	return HsvColor(hue = hue, saturation = SATURATION, value = VALUE).toColor()
}

/** [word] is lowercase, [this] is lowercase: matches only between non-alphanumerics. */
private fun String.hasWord(word: String): Boolean {
	var i = indexOf(word)
	while (i >= 0) {
		if (getOrNull(i - 1)?.isLetterOrDigit() != true && getOrNull(i + word.length)?.isLetterOrDigit() != true) return true
		i = indexOf(word, i + 1)
	}
	return false
}

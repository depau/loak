package eu.depau.loak.ui.theme

import androidx.compose.ui.graphics.Color
import com.materialkolor.hct.Hct
import kotlin.math.abs

/**
 * A family of genres sharing one colour. Colours are HCT, Material's own space, so hues are
 * perceptually even and stay apart at dot size.
 */
private class Family(
	val hue: Double,
	vararg words: String,
	val chroma: Double = 50.0,
	val tone: Double = 55.0
) {
	private val words = words.toList()

	fun matches(name: String) = words.any { name.hasWord(it) }

	fun color(): Color = Color(Hct.from(hue, chroma, tone).toInt())
}

/**
 * Order is precedence, not a wheel: the first family with a word found in the name wins, so
 * specific qualifiers (latin, hip-hop, r&b) come before the nouns and moods they qualify.
 * Hue = HCT hue; 260, the Life theme's, is left free. Chroma and tone carry the mood (angry red
 * for metal, melancholy blue for blues, muted slate for ambient, ivory for classical) wherever
 * the colour is drawn as it is; a palette style keeps or drops them as it likes.
 */
private val families = listOf(
	Family(56.0, "latin", "latino", "salsa", "bachata", "merengue", "cumbia", "reggaeton", "bossa nova", "samba", "mpb", "tango", "flamenco", "bolero", "corrido", "mariachi", "ranchera", "baile funk", "funk carioca", "sertanejo", "summer", chroma = 55.0, tone = 64.0),
	Family(84.0, "hip-hop", "hip hop", "hiphop", "rap", "trap", "drill", "grime", "boom bap", "g-funk", "phonk", "chillhop", "crunk"),
	Family(6.0, "r&b", "rnb", "r'n'b", "rhythm and blues", "rhythm & blues", "soul", "funk", "motown", "new jack swing", "doo-wop", "doo wop", "gospel", "quiet storm", "romantic", chroma = 48.0, tone = 52.0),
	Family(300.0, "dance", "edm", "house", "techno", "trance", "psytrance", "dubstep", "drum and bass", "drum & bass", "drum n bass", "dnb", "jungle", "breakbeat", "breaks", "uk garage", "speed garage", "club", "electro", "disco", "eurodance", "hardstyle", "happy hardcore", "gabber", "footwork", "party", chroma = 62.0),
	Family(114.0, "reggae", "ska", "dub", "dancehall", "rocksteady", "calypso", "soca", tone = 60.0),
	Family(140.0, "folk", "country", "americana", "bluegrass", "singer-songwriter", "acoustic", "world", "afrobeat", "afrobeats", "afro", "african", "celtic", "fado", "klezmer", "balkan", "bhangra", "bollywood", "polka", "cajun", chroma = 38.0, tone = 52.0),
	Family(318.0, "indie", "alternative", "alt-rock", "alt rock", "lo-fi", "lofi", "bedroom", "dream pop", "britpop", "shoegaze", "post-punk", "new wave", "emo", chroma = 34.0, tone = 56.0),
	Family(26.0, "rock", "metal", "punk", "grunge", "hardcore", "garage", "rockabilly", "metalcore", "deathcore", "grindcore", "psychedelic", "prog", "progressive", "stoner", "doom", "thrash", "djent", "krautrock", "surf", "industrial", "ebm", "aggressive", "angry", chroma = 60.0, tone = 47.0),
	Family(240.0, "jazz", "blues", "swing", "bebop", "bop", "big band", "ragtime", "boogie", "dixieland", "lounge", "easy listening", "fusion", "sad", "melancholy", "melancholic", chroma = 48.0, tone = 45.0),
	Family(347.0, "pop", "kpop", "jpop", "cpop", "synthpop", "electropop", "hyperpop", "europop", "cantopop", "mandopop", "bubblegum", "christian", "ccm", "worship", "oldies", chroma = 55.0, tone = 62.0),
	Family(214.0, "electronic", "electronica", "idm", "ambient", "downtempo", "chillout", "chill", "trip hop", "trip-hop", "triphop", "synthwave", "vaporwave", "chillwave", "new age", "glitch", "experimental", "darkwave", "goth", "gothic", chroma = 28.0, tone = 50.0),
	Family(93.0, "classical", "neoclassical", "orchestral", "opera", "baroque", "symphony", "symphonic", "chamber", "choral", "soundtrack", "score", "ost", "video game", "musical", "show tunes", "broadway", chroma = 14.0, tone = 76.0)
)

/** An unclassified genre: low chroma, so it never passes for one of the families. */
private const val FALLBACK_CHROMA = 16.0
private const val FALLBACK_TONE = 55.0

/** AudioMuse-AI's top tags, as the sound map's legend shows them. */
val soundMapGenres = listOf(
	"electronic" to "Electronic", "pop" to "Pop", "rock" to "Rock", "dance" to "Dance",
	"jazz" to "Jazz", "hip-hop" to "Hip-Hop", "indie" to "Indie", "rnb" to "R&B"
)

/**
 * A genre's colour: the family of the first comma/semicolon/slash/pipe-separated part of the
 * name that matches, so a multi-genre tag keeps its own order; an unknown genre gets a stable
 * hue of its own.
 */
fun genreColor(name: String): Color {
	val normalized = name.trim().lowercase()
	val family = normalized.split(',', ';', '/', '|')
		.firstNotNullOfOrNull { part -> families.firstOrNull { it.matches(part) } }
	if (family != null) return family.color()
	val hue = abs(normalized.hashCode().toLong() % 360).toDouble()
	return Color(Hct.from(hue, FALLBACK_CHROMA, FALLBACK_TONE).toInt())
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

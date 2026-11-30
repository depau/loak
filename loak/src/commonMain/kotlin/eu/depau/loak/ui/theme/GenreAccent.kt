package eu.depau.loak.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.Color

/** The colour the app wears over its theme while a genre is picked; null = the theme's own. */
class GenreAccent {
	// A list, not one value: during a navigation transition the screen being left is still
	// composed, and its dispose must not clear the colour the screen being entered just set.
	private val active = mutableStateListOf<Color>()

	val color: Color? get() = active.lastOrNull()

	fun push(color: Color): () -> Unit {
		active.add(color)
		return { active.remove(color) }
	}
}

/** Null where nothing provides one: the app's own theme, as before there was a tint. */
val LocalGenreAccent = compositionLocalOf<GenreAccent?> { null }

/** While this screen is shown, the app wears [genre]'s colour; it fades back on leaving. */
@Composable
fun GenreTint(genre: String?) {
	val accent = LocalGenreAccent.current ?: return
	val color = genre?.let(::genreColor)
	DisposableEffect(accent, color) {
		println("LOAKPROBE tint start genre=$genre color=$color")
		val release = color?.let(accent::push)
		onDispose {
			println("LOAKPROBE tint end genre=$genre")
			release?.invoke()
		}
	}
}

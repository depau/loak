package eu.depau.loak.domain.models.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamicColorScheme
import dev.zt64.compose.pipette.HsvColor
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.theme_canopy
import eu.depau.loak.generated.resources.theme_dynamic
import eu.depau.loak.generated.resources.theme_eclipse
import eu.depau.loak.generated.resources.theme_eye_gold
import eu.depau.loak.generated.resources.theme_life
import eu.depau.loak.generated.resources.theme_reef
import eu.depau.loak.generated.resources.theme_seeded
import org.jetbrains.compose.resources.StringResource
import org.koin.compose.koinInject
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.domain.manager.PreferenceManager

/**
 * Theme choices that the user can choose from. Saved by ordinal: append new ones, never reorder.
 *
 * @param seed the color the scheme is generated from, for Lo'ak's own themes
 * @param style the color style it wears until the user picks one: Content, which stays close
 *   to the seed, or Vibrant for the two themes that take it best
 */
enum class Theme(
	val title: StringResource,
	val seed: Color? = null,
	val style: PaletteStyle = PaletteStyle.Content
) {

	/**
	 * The app will be themed based on a "seed" colour.
	 *
	 * When this is selected, `accentColor(H/S/V)` settings
	 * will be exposed in the UI as a colour picker.
	 */
	Seeded(Res.string.theme_seeded),

	/**
	 * The app follows the system's colors: Android's wallpaper, the desktop accent.
	 * Where there are none, [Life].
	 */
	Dynamic(Res.string.theme_dynamic),

	Reef(Res.string.theme_reef, Color(0xFF1E9E9A), PaletteStyle.Vibrant),
	Life(Res.string.theme_life, Color(0xFF3F7FD0), PaletteStyle.Vibrant),
	Canopy(Res.string.theme_canopy, Color(0xFF3E8E4E)),
	EyeGold(Res.string.theme_eye_gold, Color(0xFFD9A520)),
	Eclipse(Res.string.theme_eclipse, Color(0xFFC4577A));

	@Composable
	fun colorScheme(accentSeed: Color? = null): ColorScheme {
		val platformContext = LocalPlatformContext.current
		val preferenceManager = koinInject<PreferenceManager>()
		val isDark = preferenceManager.themeMode.isDark()
		if (accentSeed == null && this == Dynamic) platformContext.systemColorScheme(isDark)?.let { return it }
		val theme = if (this == Dynamic) Life else this
		val seed = accentSeed ?: theme.seed ?: HsvColor(
			hue = preferenceManager.paletteAccentH,
			saturation = 1f,
			value = 1f
		).toColor()
		// A genre keeps its own mood (dark, muted, bright) whatever style the theme wears.
		val style = if (accentSeed != null) PaletteStyle.Content else preferenceManager.paletteStyle(theme)
		// Remembered on its own values here: the app's fade compares schemes by identity, so a
		// scheme rebuilt on every composition would restart the fade forever.
		return remember(seed, isDark, style) {
			println("LOAKPROBE scheme recompute seed=$seed isDark=$isDark style=$style")
			dynamicColorScheme(
				seedColor = seed,
				isDark = isDark,
				style = style,
				specVersion = ColorSpec.SpecVersion.SPEC_2025
			)
		}
	}
}

/** Whether the app is dark under this mode: what it says, or what the system says. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
	ThemeMode.System -> isSystemInDarkTheme()
	ThemeMode.Dark -> true
	ThemeMode.Light -> false
}

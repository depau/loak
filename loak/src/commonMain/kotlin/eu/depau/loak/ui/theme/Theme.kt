package eu.depau.loak.ui.theme

import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.materialkolor.ktx.animateColorScheme
import org.koin.compose.koinInject
import eu.depau.loak.domain.manager.PreferenceManager

@Composable
fun LoakTheme(
	colorScheme: ColorScheme? = null,
	content: @Composable () -> Unit
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val accentSeed = LocalGenreAccent.current?.color
	ThemeProbe.recomposed(colorScheme != null, accentSeed)
	// A screen that brings its own scheme keeps it as it is: animating a scheme that is derived
	// from the live theme (cover-art theming reads MaterialTheme.colorScheme.primary) would chase
	// its own tail, and the app never stops recomposing.
	val target = preferenceManager.theme.colorScheme(accentSeed)
	ThemeProbe.target(target)
	val scheme = colorScheme ?: animateColorScheme(target, animationSpec = { tween(450) })
	ThemeProbe.scheme(scheme, colorScheme == null)
	val motionScheme = remember { MotionScheme.expressive() }
	val shapes = Shapes(
		extraSmall = ContinuousRoundedRectangle(ShapeDefaults.ExtraSmall.topStart),
		small = ContinuousRoundedRectangle(ShapeDefaults.Small.topStart),
		medium = ContinuousRoundedRectangle(ShapeDefaults.Medium.topStart),
		large = ContinuousRoundedRectangle(ShapeDefaults.Large.topStart),
		extraLarge = ContinuousRoundedRectangle(ShapeDefaults.ExtraLarge.topStart),
		largeIncreased = ContinuousRoundedRectangle(ShapeDefaults.LargeIncreased.topStart),
		extraLargeIncreased = ContinuousRoundedRectangle(ShapeDefaults.ExtraLargeIncreased.topStart),
		extraExtraLarge = ContinuousRoundedRectangle(ShapeDefaults.ExtraExtraLarge.topStart)
	)
	MaterialExpressiveTheme(
		colorScheme = scheme,
		motionScheme = motionScheme,
		typography = typography(),
		shapes = shapes,
		content = content
	)
}

/** DIAGNOSTIC (temporary): counts LoakTheme recompositions and scheme churn to logcat. */
internal object ThemeProbe {
	private var count = 0
	private var lastAppScheme = 0
	private var lastAccent: Any? = null
	private var lastCallerProvided = false

	fun recomposed(callerProvided: Boolean, accent: Any?) {
		count++
		if (callerProvided != lastCallerProvided || accent != lastAccent) {
			println("LOAKPROBE accent=$accent caller=$callerProvided at $count")
			lastAccent = accent
			lastCallerProvided = callerProvided
		}
		if (count % 120 == 0) println("LOAKPROBE recompositions=$count accent=$accent caller=$callerProvided")
	}

	private var lastTarget = 0

	fun target(scheme: androidx.compose.material3.ColorScheme) {
		val hash = scheme.hashCode()
		if (hash != lastTarget) {
			lastTarget = hash
			println("LOAKPROBE target -> $hash")
		}
	}

	fun scheme(scheme: androidx.compose.material3.ColorScheme, appLevel: Boolean) {
		val hash = scheme.hashCode()
		if (appLevel && hash != lastAppScheme) {
			lastAppScheme = hash
			println("LOAKPROBE app scheme -> $hash")
		}
	}
}

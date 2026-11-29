package eu.depau.loak.ui.util

import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
import android.os.VibratorManager
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView

/** Compose's feedback, plus what it has no type for: un-arming, and the refresh pattern. */
@Composable
actual fun rememberHaptics(): Haptics {
	val view = LocalView.current
	val feedback = LocalHapticFeedback.current
	return remember(view, feedback) {
		Haptics { haptic ->
			when {
				haptic == Haptic.Disarm && Build.VERSION.SDK_INT >= 34 ->
					view.performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE)

				haptic == Haptic.Refreshed && Build.VERSION.SDK_INT >= 33 && playRefreshed(view) -> {}
				else -> feedback.performHapticFeedback(haptic.compose)
			}
		}
	}
}

/**
 * A soft rise into a click. Touch usage, so the system's touch feedback switch silences it like
 * any other haptic; false where the vibrator can't play the primitives.
 */
@RequiresApi(33)
private fun playRefreshed(view: View): Boolean {
	val vibrator = view.context.getSystemService(VibratorManager::class.java)?.defaultVibrator
		?: return false
	if (!vibrator.areAllPrimitivesSupported(PRIMITIVE_QUICK_RISE, PRIMITIVE_CLICK)) return false
	vibrator.vibrate(
		VibrationEffect.startComposition()
			.addPrimitive(PRIMITIVE_QUICK_RISE, .35f)
			.addPrimitive(PRIMITIVE_CLICK, .8f)
			.compose(),
		VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
	)
	return true
}

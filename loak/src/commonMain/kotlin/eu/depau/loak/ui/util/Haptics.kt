package eu.depau.loak.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** What the app tells the user through touch; [compose] is the closest Compose type. */
enum class Haptic(internal val compose: HapticFeedbackType) {
	/** A gesture went past its trigger: letting go now acts. */
	Arm(HapticFeedbackType.GestureThresholdActivate),
	/** It came back before the trigger: letting go now does nothing. */
	Disarm(HapticFeedbackType.GestureEnd),
	Confirm(HapticFeedbackType.Confirm),
	Reject(HapticFeedbackType.Reject),
	LongPress(HapticFeedbackType.LongPress),
	ToggleOn(HapticFeedbackType.ToggleOn),
	ToggleOff(HapticFeedbackType.ToggleOff),
	/** A step: a reordered slot, a letter of the scroller, a double-tap seek on the cover. */
	Tick(HapticFeedbackType.SegmentFrequentTick),
	/** A row picked up to be reordered, and put down. */
	Lift(HapticFeedbackType.LongPress),
	Drop(HapticFeedbackType.GestureEnd),
	/** A refresh came back: a little rise and click where the device can play it. */
	Refreshed(HapticFeedbackType.Confirm)
}

class Haptics(private val play: (Haptic) -> Unit) {
	operator fun invoke(haptic: Haptic) = play(haptic)

	/** For a toggle that is now [on]. */
	fun toggle(on: Boolean) = play(if (on) Haptic.ToggleOn else Haptic.ToggleOff)
}

/** Plays [Haptic]s; silent where the device has nothing to play them with (desktop, web). */
@Composable
expect fun rememberHaptics(): Haptics

/** Compose's own feedback, for platforms with nothing closer to a [Haptic]. */
@Composable
internal fun rememberComposeHaptics(): Haptics {
	val feedback = LocalHapticFeedback.current
	return remember(feedback) { Haptics { feedback.performHapticFeedback(it.compose) } }
}

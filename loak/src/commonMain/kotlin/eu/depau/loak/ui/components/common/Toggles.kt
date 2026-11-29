package eu.depau.loak.ui.components.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import eu.depau.loak.ui.util.rememberHaptics
import androidx.compose.material3.Checkbox as M3Checkbox
import androidx.compose.material3.Switch as M3Switch

/** Material's switch, with the toggle haptic when it flips. */
@Composable
fun Switch(
	checked: Boolean,
	onCheckedChange: ((Boolean) -> Unit)?,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	interactionSource: MutableInteractionSource? = null
) {
	ToggleHaptic(checked)
	M3Switch(checked, onCheckedChange, modifier, enabled = enabled, interactionSource = interactionSource)
}

/** Material's checkbox, with the toggle haptic when it flips. */
@Composable
fun Checkbox(
	checked: Boolean,
	onCheckedChange: ((Boolean) -> Unit)?,
	modifier: Modifier = Modifier,
	enabled: Boolean = true
) {
	ToggleHaptic(checked)
	M3Checkbox(checked, onCheckedChange, modifier, enabled = enabled)
}

/**
 * The toggle haptic, on or off as [on] says, when [state] changes once shown. Watching the value
 * rather than the click covers every row that flips its control itself
 * (`onCheckedChange = null`), and cycles whose next state the click can't tell (repeat).
 * ponytail: a value that loads after the control is shown would tick; none does today.
 */
@Composable
fun ToggleHaptic(on: Boolean, state: Any = on) {
	val haptics = rememberHaptics()
	var shown by remember { mutableStateOf(state) }
	LaunchedEffect(state) {
		if (state != shown) haptics.toggle(on)
		shown = state
	}
}

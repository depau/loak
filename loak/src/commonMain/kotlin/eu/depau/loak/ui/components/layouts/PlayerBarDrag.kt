package eu.depau.loak.ui.components.layouts

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import eu.depau.loak.ui.screens.nowPlaying.LocalPlayerSheet
import eu.depau.loak.ui.screens.nowPlaying.PlayerSheetState
import eu.depau.loak.ui.util.Haptic
import eu.depau.loak.ui.util.Haptics
import eu.depau.loak.ui.util.rememberHaptics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The player bar's vertical drag: up opens the player, following the finger; down, while it's
 * closed, pulls the bar away, and letting go past the trigger closes the player ([onDismiss]).
 * The bar stays pulled down while it hides; [reset] once a song is back.
 */
@Stable
internal class PlayerBarDrag(
	private val sheet: PlayerSheetState,
	private val haptics: Haptics,
	private val scope: CoroutineScope,
	private val triggerPx: Float,
	private val onDismiss: () -> Unit
) {
	/** How far the bar is pulled down, in pixels of finger travel. */
	var down by mutableFloatStateOf(0f)
		private set

	val armed get() = down >= triggerPx

	val state = DraggableState { delta ->
		if (down > 0f || (delta > 0f && !sheet.isVisible)) {
			val wasArmed = armed
			down = (down + delta).coerceAtLeast(0f)
			if (armed != wasArmed) haptics(if (armed) Haptic.Arm else Haptic.Disarm)
		} else sheet.dragBy(delta)
	}

	fun settle(velocity: Float) {
		when {
			down == 0f -> sheet.settle(velocity)
			armed -> {
				haptics(Haptic.Confirm)
				onDismiss()
			}

			else -> scope.launch {
				animate(down, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { v, _ ->
					down = v
				}
			}
		}
	}

	fun reset() {
		down = 0f
	}

	/** Where the bar is drawn: with the finger up to the trigger, then at a third of its pace. */
	fun offset() = if (down <= triggerPx) down else triggerPx + (down - triggerPx) / 3f

	/** How far towards the trigger, 0 to 1. */
	fun progress() = (down / triggerPx).coerceIn(0f, 1f)
}

@Composable
internal fun rememberPlayerBarDrag(onDismiss: () -> Unit): PlayerBarDrag {
	val sheet = LocalPlayerSheet.current
	val haptics = rememberHaptics()
	val scope = rememberCoroutineScope()
	val triggerPx = with(LocalDensity.current) { 56.dp.toPx() }
	return remember(sheet, haptics, triggerPx) {
		PlayerBarDrag(sheet, haptics, scope, triggerPx, onDismiss)
	}
}

/** Draws the bar where [drag] pulled it: lower, fainter, and smaller once armed. */
@Composable
internal fun Modifier.pulledDown(drag: PlayerBarDrag): Modifier {
	val scale by animateFloatAsState(
		if (drag.armed) .92f else 1f,
		spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
	)
	return graphicsLayer {
		translationY = drag.offset()
		alpha = 1f - .5f * drag.progress()
		scaleX = scale
		scaleY = scale
	}
}

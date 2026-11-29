package eu.depau.loak.ui.components.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import eu.depau.loak.ui.util.Haptic
import eu.depau.loak.ui.util.rememberHaptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** What swiping a [SwipeActions] one way does once let go past the trigger. */
class SwipeAction(
	val icon: ImageVector,
	val label: String,
	val onSwipe: () -> Unit,
	/** A removal: the error colours, and the content slides off before [onSwipe] runs. */
	val removes: Boolean = false
)

/**
 * Swipe actions as Material You does them: the content follows the finger up to [trigger],
 * then jumps a little ahead and drags behind the finger past it, while the action under it
 * fills with colour and grows; a tick says it's armed, another that it's not anymore. Only
 * where the finger lets go counts, not how fast: a flick in a scrolling list never acts.
 *
 * [start] is revealed by a swipe towards the end, [end] by one towards the start. With
 * [background], a slab under the content takes the colour; without (content that floats, like
 * the mini player), only the action's icon does. [content] gets the way it's being swiped.
 */
@Composable
fun SwipeActions(
	start: SwipeAction?,
	end: SwipeAction?,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	trigger: Dp = 72.dp,
	shape: Shape = RectangleShape,
	background: Boolean = true,
	content: @Composable (direction: SwipeToDismissBoxValue) -> Unit
) {
	val haptics = rememberHaptics()
	val scope = rememberCoroutineScope()
	val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	val triggerPx = with(LocalDensity.current) { trigger.toPx() }
	val magnetPx = with(LocalDensity.current) { 8.dp.toPx() }
	val currentStart by rememberUpdatedState(start)
	val currentEnd by rememberUpdatedState(end)

	// where the finger is, towards the end positive; what's drawn follows from it
	var raw by remember { mutableFloatStateOf(0f) }
	var dragging by remember { mutableStateOf(false) }
	var width by remember { mutableIntStateOf(0) }
	var settle by remember { mutableStateOf<Job?>(null) }

	val action = when {
		raw > 0f -> start
		raw < 0f -> end
		else -> null
	}
	val armed = action != null && abs(raw) >= triggerPx
	val magnet by animateFloatAsState(
		if (armed) magnetPx else 0f,
		spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
	)
	LaunchedEffect(armed) {
		if (dragging) haptics(if (armed) Haptic.Arm else Haptic.Disarm)
	}

	fun release() {
		dragging = false
		val swiped = (if (raw > 0f) currentStart else currentEnd)
			?.takeIf { abs(raw) >= triggerPx }
		settle = scope.launch {
			if (swiped?.removes == true) {
				// the finger distance that draws the content just past the edge
				val off = triggerPx + (width + magnetPx - triggerPx).coerceAtLeast(0f) * 3f
				animate(
					raw, sign(raw) * off,
					animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
				) { v, _ -> raw = v }
				swiped.onSwipe()
				raw = 0f
				return@launch
			}
			swiped?.onSwipe()
			animate(
				raw, 0f,
				animationSpec = spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow)
			) { v, _ -> raw = v }
		}
	}

	val drag = rememberDraggableState { delta ->
		val next = raw + delta
		// no action that way: the content stays put
		raw = when {
			next > 0f && currentStart == null -> 0f
			next < 0f && currentEnd == null -> 0f
			else -> next
		}
	}

	Box(
		modifier
			.onSizeChanged { width = it.width }
			.semantics {
				if (enabled) customActions = listOfNotNull(start, end).map {
					CustomAccessibilityAction(it.label) { it.onSwipe(); true }
				}
			}
			.draggable(
				drag,
				Orientation.Horizontal,
				enabled = enabled,
				reverseDirection = rtl,
				onDragStarted = {
					settle?.cancel()
					dragging = true
				},
				onDragStopped = { release() }
			),
		propagateMinConstraints = true
	) {
		if (action != null) {
			val colors = MaterialTheme.colorScheme
			val armedColor = if (action.removes) colors.errorContainer else colors.primaryContainer
			val fill by animateColorAsState(if (armed) armedColor else colors.surfaceContainerHighest)
			val tint by animateColorAsState(
				if (armed) (if (action.removes) colors.onErrorContainer else colors.onPrimaryContainer)
				else colors.onSurfaceVariant
			)
			val progress = (abs(raw) / triggerPx).coerceIn(0f, 1f)
			val pop by animateFloatAsState(
				if (armed) 1.2f else 1f,
				spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
			)
			Box(
				Modifier
					.matchParentSize()
					.clip(shape)
					.then(if (background) Modifier.background(fill) else Modifier)
					.padding(horizontal = 20.dp)
			) {
				Box(
					Modifier
						.align(if (raw > 0f) Alignment.CenterStart else Alignment.CenterEnd)
						.graphicsLayer {
							val scale = (.6f + .4f * progress) * pop
							scaleX = scale
							scaleY = scale
							alpha = progress.coerceAtLeast(.3f)
						}
						.size(40.dp)
						.clip(CircleShape)
						.background(if (background) Color.Transparent else fill),
					contentAlignment = Alignment.Center
				) {
					Icon(action.icon, action.label, tint = tint)
				}
			}
		}
		Box(
			Modifier.offset {
				val shown = (rubber(raw, triggerPx) + sign(raw) * magnet) * if (rtl) -1 else 1
				IntOffset(shown.roundToInt(), 0)
			},
			propagateMinConstraints = true
		) {
			content(
				when {
					raw > 0f -> SwipeToDismissBoxValue.StartToEnd
					raw < 0f -> SwipeToDismissBoxValue.EndToStart
					else -> SwipeToDismissBoxValue.Settled
				}
			)
		}
	}
}

/** 1:1 up to the trigger, then at a third of the finger's pace: past it, it resists. */
private fun rubber(raw: Float, trigger: Float): Float {
	val distance = abs(raw)
	return if (distance <= trigger) raw else sign(raw) * (trigger + (distance - trigger) / 3f)
}

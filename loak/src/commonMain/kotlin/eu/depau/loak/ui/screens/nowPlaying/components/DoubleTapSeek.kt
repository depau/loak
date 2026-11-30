package eu.depau.loak.ui.screens.nowPlaying.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.count_seconds
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.ChevronForward
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.theme.CoverArtShape
import eu.depau.loak.ui.util.Haptic
import eu.depau.loak.ui.util.rememberHaptics
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val SeekStep = 10.seconds

/** How long a single tap on a side waits for a second one before it acts as a tap. */
private val DoubleTapWindow = 250.milliseconds

/** After a seek tap, how long another tap on either side seeks again instead of being a tap. */
private const val AccumulateMs = 700L

/** How long the overlay stays after the last seek tap, before fading out. */
private val OverlayHold = 500.milliseconds

/**
 * YouTube Music's double-tap seek on the cover ([content]): a double tap (or double click) on
 * its left or right third seeks back or ahead [SeekStep], each further tap there within
 * [AccumulateMs] another step, under a half-moon on that side counting the seconds.
 *
 * A single tap on a side runs [onTap] once no second tap came within [DoubleTapWindow]; the
 * middle third is left to the cover's own click, at once.
 */
@Composable
fun DoubleTapSeek(
	enabled: Boolean,
	onTap: (() -> Unit)?,
	modifier: Modifier = Modifier,
	content: @Composable BoxScope.() -> Unit
) {
	val player = koinInject<MediaPlayerViewModel>()
	val haptics = rememberHaptics()
	val scope = rememberCoroutineScope()
	val tap by rememberUpdatedState(onTap)
	var side by remember { mutableIntStateOf(1) }
	var count by remember { mutableIntStateOf(0) }
	var shown by remember { mutableStateOf(false) }
	LaunchedEffect(side, count, shown) {
		if (shown) {
			delay(OverlayHold)
			shown = false
		}
	}

	Box(
		modifier.pointerInput(enabled, haptics) {
			if (!enabled) return@pointerInput
			var lastSide = 0
			var lastSeekAt = Long.MIN_VALUE / 2
			var pendingTap: Job? = null
			awaitEachGesture {
				// before the cover's clickable, so a side tap can be kept from it
				val down = awaitFirstDown(false, PointerEventPass.Initial)
				if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) {
					return@awaitEachGesture
				}
				val tapSide = when {
					down.position.x < size.width / 3f -> -1
					down.position.x > size.width * 2 / 3f -> 1
					else -> 0
				}
				val seeking = tapSide != 0 && down.uptimeMillis - lastSeekAt <= AccumulateMs
				// the first tap is still waiting: this one may make it a double tap
				val double = !seeking && tapSide != 0 && tapSide == lastSide
					&& pendingTap?.isActive == true
				if (double) pendingTap?.cancel()
				val slop = viewConfiguration.touchSlop
				val longPressMs = viewConfiguration.longPressTimeoutMillis
				var up = down
				while (!up.changedToUpIgnoreConsumed()) {
					up = awaitPointerEvent(PointerEventPass.Initial).changes
						.firstOrNull { it.id == down.id } ?: break
					// a swipe to the next song, not a tap
					if ((up.position - down.position).getDistance() > slop) break
				}
				val held = up.uptimeMillis - down.uptimeMillis
				if (!up.changedToUpIgnoreConsumed() || held > longPressMs) {
					// not a tap after all: the first one stands
					if (double) tap?.invoke()
					return@awaitEachGesture
				}
				lastSide = tapSide
				if (tapSide == 0) return@awaitEachGesture
				up.consume()
				if (!seeking && !double) {
					pendingTap = scope.launch {
						delay(DoubleTapWindow)
						tap?.invoke()
					}
					return@awaitEachGesture
				}
				if (seeking && tapSide == side) count++ else {
					side = tapSide
					count = 1
				}
				shown = true
				lastSeekAt = up.uptimeMillis
				player.seekBy(SeekStep * tapSide)
				haptics(Haptic.Tick)
			}
		}
	) {
		content()
		val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 100 else 200))
		if (alpha > 0f) SeekOverlay(
			side = side,
			seconds = count * SeekStep.inWholeSeconds.toInt(),
			modifier = Modifier
				.matchParentSize()
				.clip(CoverArtShape)
				.graphicsLayer { this.alpha = alpha }
		)
	}
}

/** A half-moon on [side] of the cover, with chevrons pointing that way and the seconds seeked. */
@Composable
private fun SeekOverlay(side: Int, seconds: Int, modifier: Modifier) {
	val shadow = Shadow(Color.Black.copy(alpha = .4f), Offset(0f, 2f), 6f)
	Box(
		modifier.drawBehind {
			drawCircle(
				Color.White.copy(alpha = .22f),
				radius = size.width * .58f,
				center = Offset(if (side < 0) 0f else size.width, size.height / 2)
			)
		}
	) {
		Column(
			Modifier
				.align(if (side < 0) Alignment.CenterStart else Alignment.CenterEnd)
				.fillMaxWidth(.58f),
			horizontalAlignment = Alignment.CenterHorizontally
		) {
			// the glyph is a quarter of the icon's width: tight like the mock's chevrons
			Row(horizontalArrangement = Arrangement.spacedBy((-25).dp)) {
				repeat(3) {
					Icon(
						Icons.Outlined.ChevronForward,
						null,
						Modifier.size(36.dp).scale(scaleX = side.toFloat(), scaleY = 1f),
						tint = Color.White
					)
				}
			}
			Text(
				pluralStringResource(Res.plurals.count_seconds, seconds, seconds),
				color = Color.White,
				style = MaterialTheme.typography.labelLarge.copy(shadow = shadow)
			)
		}
	}
}

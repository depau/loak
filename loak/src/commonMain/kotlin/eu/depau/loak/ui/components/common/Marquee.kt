package eu.depau.loak.ui.components.common

import androidx.compose.animation.core.tween
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import eu.depau.loak.di.LocalCoveredByPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.seconds

@Composable
fun MarqueeText(
	text: String,
	style: TextStyle = LocalTextStyle.current,
	modifier: Modifier = Modifier
) {
	Marquee(modifier) { scrolling, onOverflow ->
		Text(
			text,
			maxLines = 1,
			softWrap = false,
			overflow = if (scrolling) TextOverflow.Clip else TextOverflow.Ellipsis,
			style = style,
			onTextLayout = { if (!scrolling) onOverflow(it.hasVisualOverflow || it.isLineEllipsized(0)) }
		)
	}
}

@Composable
fun MarqueeText(
	text: AnnotatedString,
	style: TextStyle = LocalTextStyle.current,
	inlineContent: PersistentMap<String, InlineTextContent> = persistentMapOf(),
	modifier: Modifier = Modifier
) {
	Marquee(modifier) { scrolling, onOverflow ->
		Text(
			text,
			maxLines = 1,
			softWrap = false,
			overflow = if (scrolling) TextOverflow.Clip else TextOverflow.Ellipsis,
			style = style,
			inlineContent = inlineContent,
			onTextLayout = { if (!scrolling) onOverflow(it.hasVisualOverflow || it.isLineEllipsized(0)) }
		)
	}
}

private const val MARQUEE_SCROLL_MS = 6000

/** Back and forth this many times, then rest, so a still list stops drawing (as basicMarquee does). */
private const val MARQUEE_CYCLES = 3

/**
 * Text that doesn't fit scrolls back and forth a few times, then rests. At rest it's laid out
 * in the row's width and ends in an ellipsis, like any other row's text; only while scrolling
 * is it laid out whole, inside a horizontal scroll with fading edges.
 */
@Composable
private fun Marquee(
	modifier: Modifier = Modifier,
	edgeWidth: Dp = 16.dp,
	content: @Composable (scrolling: Boolean, onOverflow: (Boolean) -> Unit) -> Unit
) {
	val scrollState = rememberScrollState()
	val edgeWidthPx = with(LocalDensity.current) { edgeWidth.toPx() }
	var overflows by remember { mutableStateOf(false) }
	var scrolling by remember { mutableStateOf(false) }

	val covered = LocalCoveredByPlayer.current
	LaunchedEffect(overflows, covered) {
		if (covered || !overflows) return@LaunchedEffect

		try {
			repeat(MARQUEE_CYCLES) {
				delay(1.seconds)

				scrolling = true
				scrollState.scrollTo(0)
				// the whole text is laid out in the scroll on the next frame; until a scroll
				// has been laid out its extent reads Int.MAX_VALUE
				val maxValue = snapshotFlow { scrollState.maxValue }.first { it != Int.MAX_VALUE }
				scrollState.animateScrollTo(
					value = maxValue,
					animationSpec = tween(MARQUEE_SCROLL_MS)
				)

				delay(1.seconds)

				scrollState.animateScrollTo(
					value = 0,
					animationSpec = tween(MARQUEE_SCROLL_MS)
				)
				scrolling = false
			}
		} finally {
			scrolling = false
		}
	}

	Box(
		modifier = modifier
			.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
			.drawWithContent {
				drawContent()
				if (!scrolling) return@drawWithContent

				val startFadeAlpha = (scrollState.value / edgeWidthPx).coerceIn(0f, 1f)
				val endFadeAlpha =
					((scrollState.maxValue - scrollState.value) / edgeWidthPx).coerceIn(0f, 1f)

				if (startFadeAlpha > 0f) {
					drawFadingEdge(
						isStart = true,
						width = edgeWidthPx,
						alpha = startFadeAlpha
					)
				}

				if (endFadeAlpha > 0f) {
					drawFadingEdge(
						isStart = false,
						width = edgeWidthPx,
						alpha = endFadeAlpha
					)
				}
			}
	) {
		if (scrolling) {
			Row(Modifier.horizontalScroll(scrollState, false)) {
				content(true) {}
			}
		} else {
			content(false) { overflows = it }
		}
	}
}

private fun ContentDrawScope.drawFadingEdge(
	isStart: Boolean,
	width: Float,
	alpha: Float
) {
	val gradientColors = listOf(Color.Black, Color.Transparent)

	val startX = if (isStart) 0f else size.width - width
	val endX = if (isStart) width else size.width

	val startPoint = if (isStart) Offset(startX, 0f) else Offset(endX, 0f)
	val endPoint = if (isStart) Offset(endX, 0f) else Offset(startX, 0f)

	drawRect(
		brush = Brush.linearGradient(
			colors = gradientColors,
			start = startPoint,
			end = endPoint
		),
		topLeft = Offset(startX, 0f),
		size = Size(width, size.height),
		blendMode = BlendMode.DstOut,
		alpha = alpha
	)
}

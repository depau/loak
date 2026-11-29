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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentMapOf
import eu.depau.loak.di.LocalCoveredByPlayer
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

@Composable
fun MarqueeText(
	text: String,
	style: TextStyle = LocalTextStyle.current,
	modifier: Modifier = Modifier
) {
	Marquee(modifier) {
		Text(text, maxLines = 1, style = style)
	}
}

@Composable
fun MarqueeText(
	text: AnnotatedString,
	style: TextStyle = LocalTextStyle.current,
	inlineContent: PersistentMap<String, InlineTextContent> = persistentMapOf(),
	modifier: Modifier = Modifier
) {
	Marquee(modifier) {
		Text(text, maxLines = 1, style = style, inlineContent = inlineContent)
	}
}

private const val MARQUEE_SCROLL_MS = 6000

/** Back and forth this many times, then rest, so a still list stops drawing (as basicMarquee does). */
private const val MARQUEE_CYCLES = 3

@Composable
private fun Marquee(
	modifier: Modifier = Modifier,
	edgeWidth: Dp = 16.dp,
	content: @Composable () -> Unit
) {
	val scrollState = rememberScrollState()
	val edgeWidthPx = with(LocalDensity.current) { edgeWidth.toPx() }

	val covered = LocalCoveredByPlayer.current
	LaunchedEffect(scrollState.maxValue, covered) {
		if (covered || scrollState.maxValue == 0) return@LaunchedEffect

		repeat(MARQUEE_CYCLES) {
			delay(1.seconds)

			scrollState.animateScrollTo(
				value = scrollState.maxValue,
				animationSpec = tween(MARQUEE_SCROLL_MS)
			)

			delay(1.seconds)

			scrollState.animateScrollTo(
				value = 0,
				animationSpec = tween(MARQUEE_SCROLL_MS)
			)
		}
	}

	Box(
		modifier = modifier
			.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
			.drawWithContent {
				drawContent()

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
		Row(
			modifier = Modifier.horizontalScroll(scrollState, false)
		) {
			content()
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

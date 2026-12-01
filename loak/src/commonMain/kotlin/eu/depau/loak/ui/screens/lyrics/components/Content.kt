package eu.depau.loak.ui.screens.lyrics.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.info_lyrics_provider
import eu.depau.loak.ui.util.lyricsProviderLabel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.lyrics.LyricsResult
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.util.calculateWordProgress
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Composable
fun LyricsScreenContent(
	data: LyricsResult?,
	onRefresh: () -> Unit,
	isSelecting: Boolean,
	selectedIndices: ImmutableList<Int>,
	onAddSelectedIndex: (Int) -> Unit,
	onRemoveSelectedIndex: (Int) -> Unit,
	onRestartAtIndex: (Int) -> Unit,
	duration: Duration,
	currentDuration: Duration,
	lyricOffset: Duration,
	contentPadding: PaddingValues
) {
	val density = LocalDensity.current
	val player = koinInject<MediaPlayerViewModel>()
	val preferenceManager = koinInject<PreferenceManager>()

	val listState = rememberLazyListState()
	val centered = LocalLyricsCentered.current
	val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

	val lyrics = data?.lines
	val isSynced = data?.isSynced == true
	val providerName = data?.providerName
	val maxSelectionChars = 150
	fun totalSelectedChars(): Int =
		selectedIndices.sumOf { lyrics?.getOrNull(it)?.text?.length ?: 0 }

	if (lyrics.isNullOrEmpty()) return LyricsScreenPlaceholder(onRefresh = onRefresh)

	// Positive offset makes a line activate earlier: we compare playback time against
	// (line.time - offset), exactly like feishin's "lyrics appear faster" delay.
	val activeIndex = if (isSynced) {
		lyrics.indexOfLast { line ->
			line.time != null && currentDuration >= line.time.minus(lyricOffset)
		}
	} else -1

	// the user scrolling (drag, fling, wheel) and a few seconds after: autoscroll waits, every
	// line is sharp, and only the list's edges fade
	var autoscrolling by remember { mutableStateOf(false) }
	var browsing by remember { mutableStateOf(false) }
	val userScrolling = listState.isScrollInProgress && !autoscrolling
	LaunchedEffect(userScrolling) {
		if (userScrolling) browsing = true
		else {
			delay(3.seconds)
			browsing = false
		}
	}
	val blur = preferenceManager.lyricsBlur
	val edgeFade by animateFloatAsState(if (browsing && blur) 1f else 0f)

	val lyricsAutoscroll = preferenceManager.lyricsAutoscroll
		&& !isSelecting
		&& isSynced
		&& !browsing

	LaunchedEffect(activeIndex, isSelecting, browsing) {
		if (!lyricsAutoscroll) return@LaunchedEffect

		val layoutInfo = listState.layoutInfo
		val activeItem = layoutInfo.visibleItemsInfo
			.firstOrNull { it.index == activeIndex }

		if (activeItem != null) {
			val itemCenter = activeItem.offset + activeItem.size / 2
			val viewportCenter =
				(layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
			val distance = itemCenter - viewportCenter
			val thresholdPx = with(density) { 24.dp.toPx() }

			if (abs(distance) > thresholdPx) {
				autoscrolling = true
				try {
					listState.animateScrollBy(
						value = distance.toFloat(),
						animationSpec = spring(
							stiffness = Spring.StiffnessLow,
							dampingRatio = Spring.DampingRatioNoBouncy
						)
					)
				} finally {
					autoscrolling = false
				}
			}
		} else if (activeIndex >= 0) {
			launch {
				delay(500.milliseconds)
				val viewportCenter =
					(layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
				val scrollOffset = -(viewportCenter / 2)

				autoscrolling = true
				try {
					listState.animateScrollToItem(
						index = activeIndex,
						scrollOffset = scrollOffset
					)
				} finally {
					autoscrolling = false
				}
			}
		}
	}

	LazyColumn(
		Modifier
			.fillMaxSize()
			.graphicsLayer {
				compositingStrategy =
					if (edgeFade > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
			}
			.drawWithContent {
				drawContent()
				if (edgeFade > 0f) {
					val edge = (96.dp.toPx() / size.height).coerceAtMost(.5f)
					val faded = Color.Black.copy(alpha = 1f - edgeFade)
					drawRect(
						Brush.verticalGradient(
							0f to faded,
							edge to Color.Black,
							1f - edge to Color.Black,
							1f to faded
						),
						blendMode = BlendMode.DstIn
					)
				}
			},
		state = listState,
		contentPadding = contentPadding + PaddingValues(top = 16.dp)
	) {
		itemsIndexed(lyrics) { index, line ->
			val isActive = if (isSynced) index == activeIndex else true
			val isSelected = selectedIndices.contains(index)
			val isEmphasised = (isActive && !isSelecting) || isSelected
			val distance = abs(index - activeIndex)

			val lineTime = line.time?.minus(lyricOffset) ?: 0.milliseconds
			val preEmphasis = 200.milliseconds
			val nextTime = lyrics.getOrNull(index + 1)?.time?.minus(lyricOffset)
				?: (duration - lyricOffset)
			val lineDuration =
				(nextTime - lineTime).coerceAtLeast(1.milliseconds)
			val effectiveStart = lineTime - preEmphasis
			val effectiveDuration = lineDuration + preEmphasis

			val lineProgress = when {
				currentDuration < effectiveStart -> 0f
				currentDuration >= effectiveStart + effectiveDuration -> 1f
				else -> ((currentDuration - effectiveStart) / effectiveDuration)
					.toFloat()
					.coerceIn(0f..1f)
			}

			val lineBackgroundColor by animateColorAsState(
				if (isSelected)
					MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
				else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0f)
			)
			val lineScale by animateFloatAsState(
				targetValue = when {
					!isSynced -> 1f
					isEmphasised -> 1.05f
					else -> 0.98f
				},
				animationSpec = spring(stiffness = Spring.StiffnessLow)
			)
			val linePaddingY by animateDpAsState(
				targetValue = if (isEmphasised) 20.dp else 12.dp,
				animationSpec = MaterialTheme.motionScheme.slowSpatialSpec()
			)
			val lineOffsetY by animateDpAsState(
				targetValue = when {
					isActive || isSelecting || !isSynced -> 0.dp
					(index > activeIndex) -> 8.dp
					else -> (-8).dp
				},
				animationSpec = spring(stiffness = Spring.StiffnessLow)
			)
			val lineBlurRadius by animateDpAsState(
				targetValue = when {
					isSelecting || browsing || !isSynced || distance < 3 -> 0.dp
					else -> 4.5.dp
				},
				animationSpec = spring(stiffness = Spring.StiffnessLow)
			)

			val highlight = if (isSelecting) isSelected else isActive
			val progress = when {
				isSelecting -> if (isSelected) 1f else 0f
				!isSynced -> 1f
				isActive -> line.words
					?.takeIf { it.isNotEmpty() }
					?.calculateWordProgress(line.text, currentDuration.plus(lyricOffset))
					?: lineProgress

				else -> 0f
			}

			LyricsScreenKaraokeText(
				text = line.text,
				progress = progress,
				isActive = highlight,
				isSynced = isSynced,
				onClick = {
					if (isSelecting) {
						val lineTextLength = line.text.length
						if (selectedIndices.isEmpty()) {
							if (lineTextLength <= maxSelectionChars) {
								onAddSelectedIndex(index)
							}
						} else {
							if (index in selectedIndices) {
								val isEndpoint =
									index == selectedIndices.first() || index == selectedIndices.last()

								if (isEndpoint) {
									onRemoveSelectedIndex(index)
								} else {
									// restart the selection at the tapped index
									// if it's in the middle of the range
									onRestartAtIndex(index)
								}
							} else {
								val minIndex = selectedIndices.minOrNull() ?: index
								val maxIndex = selectedIndices.maxOrNull() ?: index
								val isAdjacent = index == minIndex - 1 || index == maxIndex + 1
								val newChars = totalSelectedChars() + lineTextLength

								if (newChars <= maxSelectionChars) {
									// only extend the selection if the tapped line
									// is adjacent to an edge
									if (isAdjacent) {
										onAddSelectedIndex(index)
									} else {
										onRestartAtIndex(index)
									}
								}
							}
						}
					} else if (line.time != null) {
						// seek to where the playback time should be to highlight this line
						val target = (line.time?.minus(lyricOffset) ?: duration)
							.coerceIn(Duration.ZERO, duration)
						player.seek((target / duration).toFloat())
						if (player.uiState.value.isPaused) {
							player.resume()
						}
					}
				},
				modifier = Modifier
					.padding(horizontal = 16.dp)
					.graphicsLayer {
						scaleX = lineScale
						scaleY = lineScale
						// grow from the side the text hangs from, so a long line doesn't spill
						// past the padding (centred lines grow both ways)
						transformOrigin = TransformOrigin(
							when {
								centered -> .5f
								rtl -> 1f
								else -> 0f
							},
							.5f
						)
						translationY = lineOffsetY.toPx()
					}
					.then(
						if (lineBlurRadius > 0.dp && !isSelecting && blur) {
							Modifier.blur(lineBlurRadius)
						} else Modifier
					)
					.background(lineBackgroundColor, MaterialTheme.shapes.medium),
				contentPadding = PaddingValues(horizontal = 16.dp, vertical = linePaddingY)
			)
		}
		providerName?.let { providerName ->
			item {
				Text(
					stringResource(
						Res.string.info_lyrics_provider,
						lyricsProviderLabel(providerName)
					),
					textAlign = TextAlign.Center,
					modifier = Modifier.fillMaxWidth()
				)
			}
		}
	}
}

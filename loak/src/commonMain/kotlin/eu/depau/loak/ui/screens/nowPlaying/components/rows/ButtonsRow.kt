package eu.depau.loak.ui.screens.nowPlaying.components.rows

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import eu.depau.loak.ui.components.common.ToggleHaptic
import eu.depau.loak.ui.util.rememberHaptics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_next_song
import eu.depau.loak.generated.resources.action_pause
import eu.depau.loak.generated.resources.action_play
import eu.depau.loak.generated.resources.action_previous_song
import eu.depau.loak.generated.resources.action_shuffle
import eu.depau.loak.generated.resources.info_repeat_all
import eu.depau.loak.generated.resources.info_repeat_off
import eu.depau.loak.generated.resources.info_repeat_one
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.filled.Pause
import eu.depau.loak.icons.filled.Play
import eu.depau.loak.icons.filled.RepeatOn
import eu.depau.loak.icons.filled.RepeatOneOn
import eu.depau.loak.icons.filled.ShuffleOn
import eu.depau.loak.icons.filled.SkipNext
import eu.depau.loak.icons.filled.SkipPrevious
import eu.depau.loak.icons.outlined.Repeat
import eu.depau.loak.icons.outlined.Shuffle
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.util.playPauseIconPainter

/**
 * The transport row is too narrow for five buttons with usable targets: shuffle and repeat
 * move into the player's ⋮ sheet.
 */
val LocalCompactTransport = compositionLocalOf { false }

@Composable
fun NowPlayingButtonsRow() {
	val compact = LocalCompactTransport.current
	val player = koinInject<MediaPlayerViewModel>()
	val playerState by player.uiState.collectAsState()
	val interactionSource = remember { MutableInteractionSource() }
	val isPressed by interactionSource.collectIsPressedAsState()
	val scale = remember { Animatable(1f) }
	val enabled = playerState.currentSong != null
	val haptics = rememberHaptics()
	// a cycle (off, all, one): the click can't tell which comes next, the state can
	ToggleHaptic(on = playerState.repeatMode != 0, state = playerState.repeatMode)

	val repeatStateDescription = stringResource(when (playerState.repeatMode) {
		1 -> Res.string.info_repeat_one
		2 -> Res.string.info_repeat_all
		else -> Res.string.info_repeat_off
	})

	LaunchedEffect(isPressed) {
		if (!isPressed) {
			if (scale.value != 1f) {
				scale.animateTo(
					targetValue = 1.2f,
					animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing)
				)
				scale.animateTo(
					targetValue = 1f,
					animationSpec = spring(
						dampingRatio = Spring.DampingRatioMediumBouncy,
						stiffness = Spring.StiffnessLow
					)
				)
			}
		} else {
			scale.animateTo(0.95f)
		}
	}

	Row(
		modifier = Modifier.widthIn(max = 400.dp),
		horizontalArrangement = Arrangement.spacedBy(16.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		if (!compact) IconButton(
			modifier = Modifier
				.weight(1f)
				.aspectRatio(1f)
				.semantics {
					toggleableState = ToggleableState(playerState.isShuffleEnabled)
				},
			onClick = {
				haptics.toggle(!playerState.isShuffleEnabled)
				player.toggleShuffle()
			},
			enabled = enabled,
		) {
			Icon(
				imageVector = if (playerState.isShuffleEnabled)
					Icons.Filled.ShuffleOn
				else Icons.Outlined.Shuffle,
				contentDescription = stringResource(Res.string.action_shuffle),
				modifier = Modifier.size(24.dp)
			)
		}
		IconButton(
			modifier = Modifier.weight(1f).aspectRatio(1f),
			onClick = {
				player.previous()
			},
			enabled = enabled
		) {
			Icon(
				imageVector = Icons.Filled.SkipPrevious,
				contentDescription = stringResource(Res.string.action_previous_song),
				modifier = Modifier.size(32.dp)
			)
		}
		IconButton(
			modifier = Modifier
				.weight(1.3f)
				.aspectRatio(1f)
				.scale(scale.value)
				.clip(CircleShape)
				.indication(interactionSource, ripple(color = Color.Black)),
			colors = IconButtonDefaults.filledIconButtonColors(),
			onClick = {
				haptics.toggle(playerState.isPaused)
				player.togglePlay()
			},
			enabled = enabled,
			interactionSource = interactionSource
		) {
			val painter = playPauseIconPainter(playerState.isPaused)
			val description = stringResource(
				if (playerState.isPaused)
					Res.string.action_play
				else Res.string.action_pause
			)
			Box(contentAlignment = Alignment.Center) {
				// the mix's songs are on their way: a ring around it, never over it, since the
				// song playing keeps being the user's to pause
				if (playerState.isBuildingMix) CircularProgressIndicator(
					Modifier.fillMaxSize(),
					color = MaterialTheme.colorScheme.onPrimary,
					trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = .5f),
					strokeWidth = 3.dp
				)
				AnimatedContent(playerState.isLoading) { isBuffering ->
					if (!isBuffering) {
						if (painter != null) {
							Icon(
								painter = painter,
								contentDescription = description,
								modifier = Modifier.size(40.dp)
							)
						} else {
							Icon(
								imageVector = if (playerState.isPaused)
									Icons.Filled.Play
								else Icons.Filled.Pause,
								contentDescription = description,
								modifier = Modifier.size(40.dp)
							)
						}
					} else {
						CircularProgressIndicator(
							Modifier.size(40.dp),
							color = MaterialTheme.colorScheme.onPrimary,
							trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = .5f),
						)
					}
				}
			}
		}
		IconButton(
			modifier = Modifier.weight(1f).aspectRatio(1f),
			onClick = {
				player.next()
			},
			enabled = enabled,
		) {
			Icon(
				imageVector = Icons.Filled.SkipNext,
				contentDescription = stringResource(Res.string.action_next_song),
				modifier = Modifier.size(32.dp)
			)
		}
		if (!compact) IconButton(
			modifier = Modifier
				.weight(1f)
				.aspectRatio(1f)
				.semantics {
					stateDescription = repeatStateDescription
				},
			onClick = {
				player.toggleRepeat()
			},
			enabled = enabled,
		) {
			Icon(
				imageVector = when (playerState.repeatMode) {
					1 -> Icons.Filled.RepeatOneOn
					2 -> Icons.Filled.RepeatOn
					else -> Icons.Outlined.Repeat
				},
				contentDescription = null,
				modifier = Modifier.size(24.dp)
			)
		}
	}
}

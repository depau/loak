package eu.depau.loak.ui.components.layouts

import eu.depau.loak.di.CoverArtId
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import eu.depau.loak.ui.screens.nowPlaying.LocalPlayerSheet
import eu.depau.loak.ui.screens.nowPlaying.playerPill
import eu.depau.loak.ui.screens.nowPlaying.playerPillArt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import eu.depau.loak.ui.theme.ContinuousRoundedRectangle
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_close_player
import eu.depau.loak.generated.resources.action_next_song
import eu.depau.loak.generated.resources.action_previous_song
import eu.depau.loak.generated.resources.action_star
import eu.depau.loak.generated.resources.info_not_playing
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.ui.util.pickedUpFromLabel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.settings.MiniPlayerStyle
import eu.depau.loak.domain.models.settings.NavbarConfig
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.filled.Note
import eu.depau.loak.icons.filled.SkipNext
import eu.depau.loak.icons.filled.SkipPrevious
import eu.depau.loak.icons.filled.Star
import eu.depau.loak.icons.outlined.Radio
import eu.depau.loak.icons.outlined.Star
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.components.common.MarqueeText
import eu.depau.loak.ui.core.UiState
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.ui.screens.nowPlaying.viewmodels.NowPlayingViewModel
import eu.depau.loak.ui.screens.settings.viewmodels.NavtabsViewModel
import coil3.compose.LocalPlatformContext as LocalCoilPlatformContext
import eu.depau.loak.ui.util.Haptic
import eu.depau.loak.ui.util.rememberHaptics
import eu.depau.loak.ui.components.common.PlayPauseIcon
import eu.depau.loak.ui.components.common.SwipeAction
import eu.depau.loak.ui.components.common.SwipeActions

/**
 * Room the mini player keeps for the system navigation bar: none while the bottom bar pads it,
 * all of it when the bottom bar hides (fewer than two tabs).
 */
@Composable
internal fun miniPlayerNavBarPadding(): Dp {
	val navtabsState by koinViewModel<NavtabsViewModel>().state.collectAsState()
	val tabs = ((navtabsState as? UiState.Success)?.data ?: NavbarConfig.default)
		.tabs.count { tab -> tab.visible }
	return if (tabs < 2)
		with(LocalDensity.current) { WindowInsets.navigationBars.getBottom(this).toDp() }
	else 0.dp
}

@Composable
fun MiniPlayer(
	modifier: Modifier = Modifier,
	windowInsets: WindowInsets = NavigationBarDefaults.windowInsets.only(WindowInsetsSides.Horizontal),
	enabled: Boolean = true,
	/** The offline strip is right below: it keeps the room for the system bar. */
	stripBelow: Boolean = false
) {
	val player = koinInject<MediaPlayerViewModel>()
	val preferenceManager = koinInject<PreferenceManager>()
	val haptics = rememberHaptics()
	val navBarPadding = miniPlayerNavBarPadding().takeUnless { stripBelow } ?: 0.dp

	val playerState by player.uiState.collectAsState()
	val song = playerState.currentSong
	val nowPlayingViewModel = koinViewModel<NowPlayingViewModel> { parametersOf(player) }
	val songIsStarred by nowPlayingViewModel.songIsStarred.collectAsState()

	val coilPlatformContext = LocalCoilPlatformContext.current
	val imageLoader = koinInject<ImageLoader>()
	val model = remember(song?.coverArtId) {
		ImageRequest.Builder(coilPlatformContext)
			.data(song?.coverArtId?.let { CoverArtId(it) })
			.diskCachePolicy(CachePolicy.ENABLED)
			.memoryCachePolicy(CachePolicy.ENABLED)
			.build()
	}

	val detached = preferenceManager.miniPlayerStyle == MiniPlayerStyle.Detached

	// detached, it floats over the screen, or sits close on the offline strip
	val outerPadding = if (detached) 12.dp else 0.dp
	val bottomGap by animateDpAsState(if (stripBelow) 2.dp else outerPadding)
	val coverRounding by animateDpAsState(
		if (playerState.isBusy)
			46.dp
		else 8.dp
	)
	val iconSize = if (detached) 24.dp else 32.dp

	val shape = when {
		!detached -> ContinuousRoundedRectangle(0.dp)
		stripBelow -> ContinuousRoundedRectangle(16.dp, 16.dp, 8.dp, 8.dp)
		else -> ContinuousRoundedRectangle(16.dp)
	}
	// attached, it merges with the navigation bar
	val containerColor = if (detached) {
		MaterialTheme.colorScheme.surfaceContainerHigh
	} else NavigationBarDefaults.containerColor

	val playerSheet = LocalPlayerSheet.current
	val onClick = { playerSheet.open() }
	val barDrag = rememberPlayerBarDrag(player::dismissWithUndo)
	val closeLabel = stringResource(Res.string.action_close_player)

	val hasSong = song != null
	val isRadio = song?.id?.startsWith("radio_") == true
	val isInteractive = enabled && hasSong
	LaunchedEffect(hasSong) { if (hasSong) barDrag.reset() }

	AnimatedVisibility(
		visible = hasSong,
		modifier = modifier
	) {
		SwipeActions(
			start = SwipeAction(
				Icons.Filled.SkipPrevious,
				stringResource(Res.string.action_previous_song),
				player::previous
			),
			end = SwipeAction(
				Icons.Filled.SkipNext,
				stringResource(Res.string.action_next_song),
				player::next
			),
			modifier = modifier.then(
				if (detached) {
					Modifier.windowInsetsPadding(windowInsets)
				} else Modifier
			),
			enabled = isInteractive && preferenceManager.swipeToSkip,
			trigger = 56.dp,
			// the bar floats over the screen: only the action's icon takes the colour
			background = false
		) {
			Box(
				modifier = Modifier
					.wrapContentWidth()
					.widthIn(max = if (detached) 600.dp else Dp.Unspecified)
					.padding(
						bottom = if (detached) bottomGap + navBarPadding else 0.dp,
						start = outerPadding,
						end = outerPadding
					)
					.pulledDown(barDrag)
			) {
				ListItem(
					modifier = Modifier
						.dropShadow(
							shape,
							Shadow(
								radius = if (detached) 10.dp else 8.dp,
								alpha = 0.25f
							)
						)
						// the open player grows out of here, following the finger
						.playerPill(playerSheet, if (detached) 16.dp else 0.dp, containerColor)
						.draggable(
							state = barDrag.state,
							orientation = Orientation.Vertical,
							enabled = isInteractive,
							onDragStopped = { velocity -> barDrag.settle(velocity) }
						)
						.semantics {
							if (isInteractive) customActions = listOf(
								CustomAccessibilityAction(closeLabel) { player.dismissWithUndo(); true }
							)
						},
					contentPadding = PaddingValues(
						start = if (detached) 10.dp else 16.dp,
						end = if (detached) 10.dp else 16.dp,
						top = if (detached) 10.dp else 16.dp,
						bottom = (if (detached) 10.dp else 12.dp) + if (detached) 0.dp else navBarPadding
					) + if (!detached)
						windowInsets.asPaddingValues()
					else PaddingValues(),
					verticalAlignment = Alignment.CenterVertically,
					colors = ListItemDefaults.colors(containerColor = containerColor),
					shapes = ListItemDefaults.shapes(
						shape = shape,
						selectedShape = shape,
						pressedShape = shape,
						focusedShape = shape,
						hoveredShape = shape,
						draggedShape = shape
					),
					onClick = {
						onClick()
					},
					// the long-press haptic is the list item's own
					onLongClick = onClick,
					leadingContent = {
						Box(contentAlignment = Alignment.Center) {
							AsyncImage(
								model = model,
								imageLoader = imageLoader,
								contentDescription = null,
								contentScale = ContentScale.Fit,
								modifier = Modifier
									.playerPillArt(playerSheet)
									.size(if (detached) 48.dp else 50.dp)
									.padding(if (playerState.isBusy) 8.dp else 0.dp)
									.clip(
										ContinuousRoundedRectangle(coverRounding)
									)
									.background(MaterialTheme.colorScheme.surfaceVariant)
							)
							if (song?.coverArtId.isNullOrEmpty()) {
								Icon(
									imageVector = if (isRadio) Icons.Outlined.Radio else Icons.Filled.Note,
									contentDescription = null,
									tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
								)
							}
							AnimatedVisibility(
								playerState.isBusy,
								modifier = Modifier.matchParentSize(),
								enter = scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec())
									+ fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
								exit = scaleOut(MaterialTheme.motionScheme.defaultSpatialSpec())
									+ fadeOut(MaterialTheme.motionScheme.defaultEffectsSpec())
							) {
								CircularProgressIndicator(
									Modifier.matchParentSize(),
									trackColor = MaterialTheme.colorScheme.primaryContainer
								)
							}
						}
					},
					trailingContent = {
						Row(
							horizontalArrangement = Arrangement.spacedBy(
								if (detached) 8.dp else 12.dp
							),
							verticalAlignment = Alignment.CenterVertically
						) {
							FilledIconButton(
								onClick = {
									haptics.toggle(playerState.isPaused)
									if (playerState.isPaused) {
										player.resume()
									} else {
										player.pause()
									}
								},
								enabled = isInteractive,
								modifier = Modifier.size(48.dp)
							) {
								PlayPauseIcon(playerState, Modifier.size(iconSize), animated = true)
							}
							// skipping is a swipe on the player, so the second button stars the song
							IconButton(
								onClick = {
									haptics.toggle(!songIsStarred)
									nowPlayingViewModel.starSong(!songIsStarred)
								},
								enabled = isInteractive && !isRadio,
								colors = IconButtonDefaults.iconButtonVibrantColors()
							) {
								Icon(
									imageVector = if (songIsStarred) Icons.Filled.Star else Icons.Outlined.Star,
									contentDescription = stringResource(Res.string.action_star),
									modifier = Modifier.size(iconSize)
								)
							}
						}
					},
					content = {
						song?.title?.let { title ->
							MarqueeText(title)
						}
					},
					supportingContent = {
						if (song != null) {
							// a queue picked up from another device says where it came from
							MarqueeText(
								pickedUpFromLabel() ?: song.artistName ?: "[unknown artist]"
							)
						} else {
							MarqueeText(stringResource(Res.string.info_not_playing))
						}
					},
					enabled = enabled
				)
				var dragging by remember { mutableStateOf(false) }
				val alpha by animateFloatAsState(
					if (dragging) 1f else .7f
				)
				val progress by animateFloatAsState(
					playerState.progress.coerceIn(0f, 1f)
				)
				val alignment = if (detached) Alignment.BottomStart else Alignment.TopStart
				Box(
					modifier = Modifier
						.matchParentSize()
						.clip(shape)
						.align(alignment),
					contentAlignment = alignment
				) {
					if (!detached) {
						Box(
							Modifier
								.background(MaterialTheme.colorScheme.surfaceBright)
								.fillMaxWidth()
								.height(3.dp)
						)
					}
					Box(
						Modifier
							.background(MaterialTheme.colorScheme.primary.copy(alpha = alpha))
							.fillMaxWidth(if (song != null) progress else 0f)
							.height(3.dp)
					)
					Box(
						Modifier
							.fillMaxWidth()
							.height(14.dp)
							.then(
								if (song != null && isInteractive)
									Modifier.pointerInput(Unit) {
										detectDragGestures(
											onDragStart = {
												dragging = true
												haptics(Haptic.Arm)
											},
											onDragEnd = {
												dragging = false
												haptics(Haptic.Drop)
											}
										) { change, _ ->
											player.seek(
												(change.position.x / size.width.toFloat()).coerceIn(
													0f,
													1f
												)
											)
											change.consume()
										}
									}
								else Modifier
							)
					)
				}

			}
		}
	}
}

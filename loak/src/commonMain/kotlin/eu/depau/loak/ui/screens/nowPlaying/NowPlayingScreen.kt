package eu.depau.loak.ui.screens.nowPlaying

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.runtime.CompositionLocalProvider
import eu.depau.loak.ui.screens.nowPlaying.components.rows.LocalCompactTransport
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.domain.models.settings.NowPlayingBackgroundStyle
import eu.depau.loak.domain.models.settings.ToolbarPosition
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_hide_queue
import eu.depau.loak.generated.resources.action_lyrics
import eu.depau.loak.generated.resources.action_navigate_back
import eu.depau.loak.generated.resources.action_show_queue
import eu.depau.loak.generated.resources.title_now_playing
import eu.depau.loak.generated.resources.title_up_next
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.filled.RightPanel
import eu.depau.loak.icons.outlined.KeyboardArrowDown
import eu.depau.loak.icons.outlined.RightPanel
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.components.common.BlendBackground
import eu.depau.loak.ui.components.common.CoverArt
import eu.depau.loak.ui.components.common.MarqueeText
import eu.depau.loak.ui.components.common.TooltipBox
import eu.depau.loak.ui.components.layouts.SheetScaffold
import eu.depau.loak.ui.components.layouts.TopBarButton
import eu.depau.loak.ui.components.layouts.offlineStripState
import eu.depau.loak.ui.components.toolbars.SheetToolbar
import eu.depau.loak.ui.screens.lyrics.LyricsScreen
import eu.depau.loak.ui.screens.nowPlaying.components.controls.NowPlayingArtworkPager
import eu.depau.loak.ui.screens.nowPlaying.components.rows.NowPlayingControlsRow
import eu.depau.loak.ui.screens.nowPlaying.viewmodels.NowPlayingViewModel
import eu.depau.loak.ui.screens.queue.QueueScreen
import eu.depau.loak.ui.theme.ContinuousRoundedRectangle
import eu.depau.loak.ui.util.LocalWindowChrome
import eu.depau.loak.ui.util.PaneWindowControls
import eu.depau.loak.ui.util.WindowChromeHost
import eu.depau.loak.ui.util.windowDragArea
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import eu.depau.loak.ui.components.common.PlayPauseIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen() {
	val preferenceManager = koinInject<PreferenceManager>()
	val player = koinInject<MediaPlayerViewModel>()

	val playerState by player.uiState.collectAsStateWithLifecycle()
	val song = playerState.currentSong

	val viewModel = koinViewModel<NowPlayingViewModel> { parametersOf(player) }
	val songIsStarred by viewModel.songIsStarred.collectAsStateWithLifecycle()

	val playerSheet = LocalPlayerSheet.current

	BoxWithConstraints(Modifier.fillMaxSize()) {
		val layout = playerPaneLayout(maxWidth, maxHeight)
		val paneWidth = (maxWidth * .42f).coerceIn(300.dp, 520.dp)
		val chrome = LocalWindowChrome.current
		playerSheet.sheetEnabled = layout != PlayerPaneLayout.Beside
		playerSheet.floating = layout == PlayerPaneLayout.Floating
		val paneShown = layout == PlayerPaneLayout.Beside && playerSheet.paneOpen
		// the room the side pane takes: the cover and controls widen as it slides out
		val paneSpace by animateDpAsState(if (paneShown) paneWidth + 16.dp else 0.dp)
		// the toolbar is the player's title bar: on top when it has a sheet below (and on
		// desktop, where it moves the window and holds its controls)
		WindowChromeHost(paneOpen = paneSpace > 0.dp) {
			Box(Modifier.fillMaxSize()) {
				SheetScaffold(
					toolbarPosition = if (chrome != null || layout != PlayerPaneLayout.Beside) ToolbarPosition.Top else ToolbarPosition.Bottom,
					toolbar = { windowInsets ->
						SheetToolbar(
							modifier = Modifier
								// the side pane runs up to the window top, next to the toolbar
								.padding(end = paneSpace)
								.then(if (chrome != null) Modifier.height(chrome.barHeight) else Modifier),
							// slim: on top, every dp of it comes out of the cover
							verticalPadding = if (chrome != null) 0.dp else 8.dp,
							windowInsets = windowInsets,
							title = { Text(stringResource(Res.string.title_now_playing)) },
							navigationIcon = {
								TopBarButton(
									onClick = { playerSheet.close() },
									content = {
										Icon(
											imageVector = Icons.Outlined.KeyboardArrowDown,
											contentDescription = stringResource(Res.string.action_navigate_back)
										)
									}
								)
							},
							actions = { if (layout != PlayerPaneLayout.Sheet) QueueToggle(layout == PlayerPaneLayout.Floating) }
						)
					}
				) { contentPadding ->
					// On desktop the toolbar above is the window's title bar, so the dismiss drag
					// lives here instead, below it: it drags the player down without competing
					// with native title-bar dragging (mobile's full-surface drag still covers it).
					val dismissDrag = rememberDraggableState { playerSheet.dragPlayer(it) }
					Box(
						Modifier.fillMaxSize().then(
							if (chrome != null) Modifier.draggable(
								state = dismissDrag,
								orientation = Orientation.Vertical,
								onDragStopped = { velocity -> playerSheet.settlePlayer(velocity) }
							) else Modifier
						)
					) {
						if (preferenceManager.nowPlayingBackgroundStyle
							== NowPlayingBackgroundStyle.Dynamic
						) {
							BlendBackground(
								coverArtId = song?.coverArtId,
								isPaused = playerState.isPaused
							)
						}
						when (layout) {
							PlayerPaneLayout.Beside -> NowPlayingHero(
								modifier = Modifier
									.fillMaxSize()
									.padding(contentPadding)
									.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
									.padding(end = paneSpace, bottom = 16.dp),
								songIsStarred = songIsStarred,
								onSetSongIsStarred = { viewModel.starSong(it) }
							)

							else -> PlayerWithSheet(
								contentPadding = contentPadding,
								song = song,
								songIsStarred = songIsStarred,
								onSetSongIsStarred = { viewModel.starSong(it) },
								floating = layout == PlayerPaneLayout.Floating
							)
						}
					}
				}
				if (paneSpace > 0.dp) {
					// Windows: flush in the corner, under the caption buttons
					val docked = chrome?.controlsInCorner == true
					NowPlayingSidePane(
						song = song,
						docked = docked,
						modifier = Modifier
							.align(Alignment.TopEnd)
							.offset { IntOffset((paneWidth + 16.dp - paneSpace).roundToPx(), 0) }
							.windowInsetsPadding(WindowInsets.systemBars)
							.then(
								if (docked) Modifier
								else Modifier.padding(top = 16.dp, end = 16.dp, bottom = 16.dp)
							)
							.width(paneWidth)
							.fillMaxHeight()
					)
				}
			}
		}
	}
}

/**
 * Where Up next and Lyrics go: a pane beside the player, a sheet under it (phones), or a sheet
 * floating over its lower third (large portrait screens).
 */
private enum class PlayerPaneLayout { Beside, Sheet, Floating }

/**
 * A pane beside the cover and controls when the window is landscape and wide, or so wide that
 * a sheet would be a waste, or a wide landscape phone (which would otherwise get a sheet with
 * a few rows visible). Otherwise a sheet under them, floating where the screen is large.
 */
private fun playerPaneLayout(width: Dp, height: Dp) = when {
	(width >= 840.dp && width >= height) || width >= 1200.dp || (width >= 640.dp && width > height * 1.5f) ->
		PlayerPaneLayout.Beside
	width >= 600.dp -> PlayerPaneLayout.Floating
	else -> PlayerPaneLayout.Sheet
}

/** Hides or shows the side pane, or the floating sheet. */
@Composable
private fun QueueToggle(floating: Boolean) {
	val sheet = LocalPlayerSheet.current
	// the floating sheet counts as hidden once it's down to its tabs, however it got there
	val shown by remember(floating) { derivedStateOf { if (floating) sheet.queue > 0f else sheet.paneOpen } }
	val label = stringResource(if (shown) Res.string.action_hide_queue else Res.string.action_show_queue)
	TooltipBox(label) {
		TopBarButton(onClick = { if (shown) sheet.hideQueue() else sheet.showSheet(sheet.lyricsTab) }) {
			Icon(
				if (shown) Icons.Filled.RightPanel else Icons.Outlined.RightPanel,
				label,
				// the panel along the bottom
				if (floating) Modifier.rotate(90f) else Modifier
			)
		}
	}
}

/** Height of the peeking tabs and of the collapsed player's row over the raised sheet. */
private val PeekHeight = 56.dp
private val ShortPeekHeight = 40.dp
private val HeaderHeight = 72.dp

/** The smallest player worth keeping above a split: a readable cover, info and controls. */
private val SplitPlayerHeight = 560.dp

private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

/**
 * Phones and portrait windows: the cover and controls, with the Up next / Lyrics sheet peeking
 * under them (or, [floating], resting at the split). Dragging up raises the sheet: first to a
 * split (the player shrinks above it, when there's room), then over the player, which
 * collapses into a row under the toolbar.
 */
@Composable
private fun PlayerWithSheet(
	contentPadding: PaddingValues,
	song: DomainSong?,
	songIsStarred: Boolean,
	onSetSongIsStarred: (Boolean) -> Unit,
	/** Large portrait screens: the sheet keeps clear of the screen's edges and rests at the split. */
	floating: Boolean
) {
	val sheet = LocalPlayerSheet.current
	val density = LocalDensity.current
	BoxWithConstraints(Modifier.fillMaxSize()) {
		val h = constraints.maxHeight.toFloat()
		// short screens: a slimmer peek leaves the controls room
		val short = maxHeight < 480.dp
		val mw = maxWidth
		val mh = maxHeight
		val peekHeight = if (short) ShortPeekHeight else PeekHeight
		// offline, the strip at the player's bottom edge (PlayerLayer) keeps under the tabs
		val stripRoom by animateDpAsState(if (offlineStripState() != null) 40.dp else 0.dp)
		val (top, peekPx, header, splitMin, margin) = with(density) {
			listOf(
				contentPadding.calculateTopPadding().toPx(),
				(peekHeight + stripRoom).toPx(),
				HeaderHeight.toPx(),
				SplitPlayerHeight.toPx(),
				if (floating) 16.dp.toPx() else 0f
			)
		}
		val navBottom = WindowInsets.navigationBars.getBottom(density).toFloat()
		// the docked sheet runs under the navigation bar, the floating one stops above it
		val bottom = if (floating) h - margin - navBottom else h
		val peekTop = bottom - peekPx - if (floating) 0f else navBottom
		val raisedTop = top + header
		// a split only where the queue still gets a good part of the screen: the floating
		// sheet's lower third, otherwise up to almost half
		val splitTop = maxOf(top + splitMin, if (floating) bottom - h / 3f else h * .55f)
		sheet.splitAvailable = peekTop - splitTop > h * .15f && h - splitTop >= h * .3f
		sheet.queueTravel = peekTop - raisedTop
		val sheetTop = { q: Float ->
			if (!sheet.splitAvailable) peekTop + (raisedTop - peekTop) * q
			else if (q <= .5f) peekTop + (splitTop - peekTop) * (q * 2f)
			else splitTop + (raisedTop - splitTop) * (q * 2f - 1f)
		}
		LaunchedEffect(floating && sheet.splitAvailable) { sheet.toRest() }

		// the player shrinks continuously into the split, then collapses into the row: the
		// hero's own layout walks it there, so this only fades it out once it has arrived
		Box(
			Modifier
				.layout { measurable, constraints ->
					val q = sheet.queueFraction
					val height = (sheetTop(minOf(q, .5f)) - top).toInt().coerceAtLeast(0)
					val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth.coerceAtLeast(0), height))
					layout(constraints.maxWidth.coerceAtLeast(0), constraints.maxHeight.coerceAtLeast(0)) { placeable.place(0, top.toInt()) }
				}
				.graphicsLayer { alpha = 1f - seg(sheet.queueFraction, .66f, .86f) }
		) {
			NowPlayingHero(
				modifier = Modifier.fillMaxSize().padding(vertical = if (short) 0.dp else 8.dp),
				songIsStarred = songIsStarred,
				onSetSongIsStarred = onSetSongIsStarred,
				// read in the layout phase, so dragging the queue never recomposes the hero
				queueFraction =
					if (sheet.splitAvailable && mw <= mh) ({ sheet.queueFraction }) else null
			)
		}

		// the collapsed player, over the raised sheet
		CollapsedPlayerRow(
			song = song,
			modifier = Modifier
				.layout { measurable, constraints ->
					val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth.coerceAtLeast(0), header.toInt().coerceAtLeast(0)))
					layout(constraints.maxWidth.coerceAtLeast(0), header.toInt().coerceAtLeast(0)) { placeable.place(0, top.toInt()) }
				}
				.graphicsLayer { alpha = seg(sheet.queueFraction, .70f, .90f) }
		)

		Surface(
			modifier = Modifier
				.layout { measurable, constraints ->
					val y = sheetTop(sheet.queueFraction)
					val x = margin.toInt()
					val placeable = measurable.measure(
						Constraints.fixed(
							(constraints.maxWidth - 2 * x).coerceAtLeast(0),
							(bottom - y).toInt().coerceAtLeast(0)
						)
					)
					layout(constraints.maxWidth.coerceAtLeast(0), constraints.maxHeight.coerceAtLeast(0)) { placeable.place(x, y.toInt()) }
				}
				.nestedScroll(sheet.sheetScroll),
			shape = if (floating) ContinuousRoundedRectangle(28.dp)
			else ContinuousRoundedRectangle(topStart = 28.dp, topEnd = 28.dp),
			// the same translucent surfaceContainer the side pane uses, so the Up next /
			// Lyrics sheet and the wide-window pane read as the same surface
			color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .72f)
		) {
			Column {
				// the floating sheet's handle moves only the sheet: down on the player itself
				// closes it, as the sheet rests raised
				val handleDrag = rememberDraggableState { sheet.dragQueue(it) }
				Box(
					Modifier.fillMaxWidth().height(peekHeight).then(
						if (floating) Modifier.draggable(
							state = handleDrag,
							orientation = Orientation.Vertical,
							onDragStopped = { velocity -> sheet.settleQueue(velocity) }
						) else Modifier
					)
				) {
					// grabber
					Box(
						Modifier
							.align(Alignment.TopCenter)
							.padding(top = 6.dp)
							.size(width = 32.dp, height = 4.dp)
							.graphicsLayer { shape = CircleShape; clip = true }
							.background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .4f))
					)
					SheetTabs(
						lyrics = sheet.lyricsTab,
						onSelect = { lyrics ->
							if (sheet.queue < .25f) sheet.showSheet(lyrics) else sheet.lyricsTab = lyrics
						},
						modifier = Modifier.align(Alignment.BottomCenter)
					)
				}
				Box(Modifier.weight(1f)) {
					if (sheet.lyricsTab) LyricsScreen(song, onFullScreen = { sheet.karaoke = true }) else QueueScreen()
				}
			}
		}
	}
}

/** Up next / Lyrics: the sheet's handle and, on wide windows, the side pane's header. */
@Composable
private fun SheetTabs(lyrics: Boolean, onSelect: (Boolean) -> Unit, modifier: Modifier = Modifier) {
	val tab = if (lyrics) 1 else 0
	// no full-width divider, and the M3 primary indicator: short, with rounded ends
	PrimaryTabRow(
		modifier = modifier,
		selectedTabIndex = tab,
		containerColor = Color.Transparent,
		indicator = {
			TabRowDefaults.PrimaryIndicator(
				modifier = Modifier.tabIndicatorOffset(tab, matchContentSize = true),
				width = Dp.Unspecified,
				shape = CircleShape
			)
		},
		divider = {}
	) {
		Tab(selected = !lyrics, onClick = { onSelect(false) }, text = { Text(stringResource(Res.string.title_up_next)) })
		Tab(selected = lyrics, onClick = { onSelect(true) }, text = { Text(stringResource(Res.string.action_lyrics)) })
	}
}

/** The player shrunk to a row: what's playing, and play / pause. Tapping it lowers the sheet. */
@Composable
private fun CollapsedPlayerRow(song: DomainSong?, modifier: Modifier = Modifier) {
	val sheet = LocalPlayerSheet.current
	val player = koinInject<MediaPlayerViewModel>()
	val playerState by player.uiState.collectAsStateWithLifecycle()
	Row(
		modifier = modifier
			.clickable(enabled = sheet.queue > .9f) { sheet.hideSheet() }
			.padding(horizontal = 16.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(12.dp)
	) {
		CoverArt(
			coverArtId = song?.coverArtId,
			shape = ContinuousRoundedRectangle(10.dp),
			modifier = Modifier.size(48.dp)
		)
		Column(Modifier.weight(1f)) {
			MarqueeText(song?.title ?: "", style = MaterialTheme.typography.titleMedium)
			MarqueeText(
				song?.artistName ?: "",
				style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
			)
		}
		IconButton(onClick = { if (playerState.isPaused) player.resume() else player.pause() }) {
			PlayPauseIcon(playerState)
		}
	}
}

/**
 * The cover and the controls, laid out for the room they get (which changes as the sheet
 * rises): the cover above the controls when it can be at least [MinArt]; beside them in
 * short, wide spaces; otherwise a thumbnail next to them. Short spaces drop the format line,
 * and narrow ones move shuffle and repeat into the ⋮ sheet.
 */
@Composable
private fun NowPlayingHero(
	modifier: Modifier,
	songIsStarred: Boolean,
	onSetSongIsStarred: (Boolean) -> Unit,
	queueFraction: (() -> Float)? = null
) {
	SubcomposeLayout(modifier) { cs ->
		val w = cs.maxWidth
		val h = cs.maxHeight
		val pad = (if (w < 360.dp.roundToPx()) 12.dp else if (w < 600.dp.roundToPx()) 20.dp else 24.dp).roundToPx()
		val gap = 16.dp.roundToPx()
		val minArt = MinArt.roundToPx()
		fun controls(slot: String, width: Int, showTechInfo: Boolean) = subcompose(slot) {
			CompositionLocalProvider(LocalCompactTransport provides (width < 300.dp.roundToPx())) {
				NowPlayingControlsRow(
					isLandscape = false,
					songIsStarred = songIsStarred,
					onSetSongIsStarred = onSetSongIsStarred,
					showTechInfo = showTechInfo
				)
			}
		}.first().measure(Constraints(maxWidth = width.coerceAtLeast(0)))
		fun art(size: Int) = subcompose("art") {
			NowPlayingArtworkPager(isLandscape = true, doubleTapSeek = true)
		}.first().measure(Constraints.fixed(size, size))

		// Compact portrait sheet: always the cover above the controls, squeezing as the
		// sheet eats the height. Past the anchor the pair walks into the collapsed row,
		// landing on its thumbnail and its text, so the handover settles instead of swapping.
		if (queueFraction != null) {
			fun lerp(from: Int, to: Int, f: Float) = (from + (to - from) * f).toInt()
			val r = seg(queueFraction(), .5f, .8f)
			// where CollapsedPlayerRow draws: 16dp padding, a 48dp cover, 12dp gaps and a
			// 48dp icon button, so its text runs from 76dp to w - 76dp in a 72dp row. The
			// hero's own first row pads itself 16dp, so its block sits that much wider out
			val thumb = 48.dp.roundToPx()
			val textX = (16.dp + 48.dp + 12.dp).roundToPx()
			val textPad = 16.dp.roundToPx()
			val row = HeaderHeight.roundToPx()
			val cw = minOf(w - 2 * pad, 560.dp.roundToPx())
			val c = controls("morph", lerp(cw, w - 2 * (textX - textPad), r), true)
			val a = minOf(w - 2 * pad, h - c.height - gap - 2 * pad, (h * .55f).toInt())
				.coerceAtLeast(0)
			val y0 = ((h - (a + gap + c.height)) / 2).coerceAtLeast(0)
			val art = art(lerp(a, thumb, r).coerceAtLeast(0))
			val artX = lerp((w - a) / 2, 16.dp.roundToPx(), r)
			val artY = lerp(y0, (row - thumb) / 2, r)
			val cX = lerp((w - cw) / 2, textX - textPad, r)
			// both centre the same two text lines, but the hero's first row centres them
			// inside its taller star / overflow buttons (58dp measured), which pushes them
			// 7dp down, so its block lands that much higher than the row's text
			val cY = lerp(y0 + a + gap, ((row - 58.dp.roundToPx()) / 2).coerceAtLeast(0), r)
			return@SubcomposeLayout layout(w, h) {
				art.place(artX, artY)
				c.place(cX, cY)
			}
		}

		// 1. cover above, the big play button's row allowing; drop the format line if that helps
		val cw = minOf(w - 2 * pad, 560.dp.roundToPx())
		val artCap = (h * .55f).toInt().coerceIn(560.dp.roundToPx(), 720.dp.roundToPx())
		for (tech in listOf(true, false)) {
			val c = controls(if (tech) "v" else "v-short", cw, tech)
			val a = minOf(w - 2 * pad, h - c.height - gap - 2 * pad, artCap)
			if (a >= minArt) {
				val art = art(a)
				val y0 = ((h - (a + gap + c.height)) / 2).coerceAtLeast(0)
				return@SubcomposeLayout layout(w, h) {
					art.place((w - a) / 2, y0)
					c.place((w - cw) / 2, y0 + a + gap)
				}
			}
		}
		// 2. cover beside: short windows, landscape phones
		if (w >= 440.dp.roundToPx()) {
			val a = minOf(h - 2 * pad, ((w - 3 * pad) * .4f).toInt(), 440.dp.roundToPx())
			val rw = w - a - 3 * pad
			if (rw >= 200.dp.roundToPx() && a >= 96.dp.roundToPx()) {
				var c = controls("h", rw, true)
				if (c.height > h - 2 * pad) c = controls("h-short", rw, false)
				val art = art(a)
				return@SubcomposeLayout layout(w, h) {
					art.place(pad, (h - a) / 2)
					c.place(2 * pad + a, ((h - c.height) / 2).coerceAtLeast(0))
				}
			}
		}
		// 3. micro: a thumbnail beside the title, the seek bar and buttons under them
		val micro = subcompose("m") {
			CompositionLocalProvider(LocalCompactTransport provides (w - 2 * pad < 300.dp.roundToPx())) {
				NowPlayingControlsRow(
					isLandscape = false,
					songIsStarred = songIsStarred,
					onSetSongIsStarred = onSetSongIsStarred,
					showTechInfo = false,
					thumbnail = {
						NowPlayingArtworkPager(Modifier.size(56.dp), isLandscape = true)
						Spacer(Modifier.width(12.dp))
					}
				)
			}
		}.first().measure(Constraints(maxWidth = (w - 2 * pad).coerceAtLeast(0)))
		layout(w, h) { micro.place(pad, ((h - micro.height) / 2).coerceAtLeast(0)) }
	}
}

/** The smallest cover worth showing above the controls; below it, a thumbnail beside them. */
private val MinArt = 128.dp

@Composable
private fun NowPlayingSidePane(
	song: DomainSong?,
	modifier: Modifier = Modifier,
	docked: Boolean = false
) {
	val sheet = LocalPlayerSheet.current
	Surface(
		modifier = modifier,
		shape = if (docked) ContinuousRoundedRectangle(topStart = 28.dp, bottomStart = 28.dp)
		else ContinuousRoundedRectangle(28.dp),
		// opaque enough that the queue's secondary text reads over a bright cover
		color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .72f)
	) {
		Column {
			// the tab row is the title bar here: it moves the window and holds its controls.
			// Its height is fixed: the controls fill whatever height they're given
			Row(Modifier.height(if (docked) 56.dp else 48.dp).windowDragArea()) {
				SheetTabs(
					lyrics = sheet.lyricsTab,
					onSelect = { sheet.lyricsTab = it },
					modifier = Modifier.weight(1f).padding(top = if (docked) 8.dp else 0.dp)
				)
				PaneWindowControls(
					if (docked) Modifier else Modifier.align(Alignment.CenterVertically).padding(end = 8.dp)
				)
			}
			Box(Modifier.weight(1f).padding(top = 8.dp)) {
				if (sheet.lyricsTab) LyricsScreen(song, onFullScreen = { sheet.karaoke = true }) else QueueScreen()
			}
		}
	}
}

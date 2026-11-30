package eu.depau.loak.ui.components.layouts

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.mutableIntStateOf
import eu.depau.loak.di.isLandscape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import eu.depau.loak.domain.discover.PreviewManager
import androidx.compose.ui.Modifier
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import eu.depau.loak.di.LocalBottomBarScrollManager
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.di.isExpanded
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import org.koin.compose.koinInject
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.settings.BottomBarCollapseMode
import eu.depau.loak.domain.models.settings.MiniPlayerStyle

@Composable
fun RootBottomBar(
	scrolled: Boolean,
	modifier: Modifier = Modifier,
	shadows: Boolean = true,
	hideMiniPlayer: Boolean = false,
	bottomBarWindowInsets: WindowInsets = NavigationBarDefaults.windowInsets,
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val scrolled =
		scrolled && preferenceManager.bottomBarCollapseMode == BottomBarCollapseMode.OnScroll
	val detached = preferenceManager.miniPlayerStyle == MiniPlayerStyle.Detached
	val progress by animateFloatAsState(
		targetValue = if (scrolled) 0f else 1f,
		animationSpec = spring(
			dampingRatio = Spring.DampingRatioLowBouncy,
			stiffness = Spring.StiffnessMediumLow
		)
	)
	val shadowFadeProgress by animateFloatAsState(
		targetValue = if (scrolled || !shadows) 0f else 1f,
		animationSpec = tween(durationMillis = 600)
	)
	val scrollManager = LocalBottomBarScrollManager.current
	val density = LocalDensity.current
	val owner = remember { Any() }
	var measuredHeight by remember { mutableStateOf(0.dp) }
	// the keyboard is up (only on touch platforms): the screen gets that height instead
	val ime = WindowInsets.ime
	val imeOpen by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
	val strip = offlineStripState()
	LaunchedEffect(scrolled, imeOpen, measuredHeight, strip != null) {
		scrollManager.barHeights[owner] = when {
			imeOpen -> 0.dp
			// collapsed, only the offline strip stays
			scrolled -> if (strip != null) 40.dp else 0.dp
			else -> measuredHeight
		}
	}
	DisposableEffect(owner) { onDispose { scrollManager.barHeights.remove(owner) } }
	if (imeOpen) return

	Column(
		modifier = modifier.onSizeChanged {
			measuredHeight = with(density) { it.height.toDp() }
		}.then(
			if (detached)
				Modifier.background(
					Brush.verticalGradient(
						0f to Color.Transparent,
						1f to MaterialTheme.colorScheme.surface.copy(alpha = shadowFadeProgress)
					)
				)
			else Modifier
		)
	) {
		val preview = koinInject<PreviewManager>().activePreview.collectAsState().value
		val expanded = LocalPlatformContext.current.isExpanded()
		val playerModifier = Modifier.graphicsLayer {
			alpha = progress.coerceIn(0f..1f)
			val y = (1f - progress) * size.height * 2
			// the attached mini player doesn't bounce above the bottom bar
			translationY = if (expanded || detached) y else y.coerceAtLeast(0f)
		}
		when {
			hideMiniPlayer -> {}
			// a preview takes the player's place until it ends or is closed
			preview != null -> PreviewBar(preview, playerModifier, enabled = !scrolled)
			expanded -> PlayerBar(playerModifier, enabled = !scrolled, stripBelow = strip != null)
			else -> MiniPlayer(playerModifier, enabled = !scrolled, stripBelow = strip != null)
		}
		// offline: under the player, above the tabs; it stays when they collapse on scroll,
		// down at the bottom of the screen
		val landscape = LocalPlatformContext.current.isLandscape()
		val navBars = WindowInsets.navigationBars
		var bottomBarHeight by remember { mutableIntStateOf(0) }
		OfflineStrip(
			strip,
			floating = detached || expanded,
			modifier = Modifier.graphicsLayer {
				translationY = (1f - progress).coerceAtLeast(0f) *
					(bottomBarHeight - navBars.getBottom(density)).coerceAtLeast(0)
			},
			// the player's room for the system bar, when no tabs pad it (a rail instead)
			bottomInset = if (landscape || expanded) {
				with(density) { navBars.getBottom(this).toDp() }
			} else miniPlayerNavBarPadding()
		)
		BottomBar(
			containerColor = if (detached)
				NavigationBarDefaults.containerColor.copy(alpha = 0f)
			else NavigationBarDefaults.containerColor,
			windowInsets = bottomBarWindowInsets,
			modifier = Modifier
				.onSizeChanged { bottomBarHeight = it.height }
				.graphicsLayer {
					alpha = progress.coerceIn(0f..1f)
					translationY = ((1f - progress) * size.height).coerceAtLeast(
						if (detached) -2048f else 0f
					)
				},
			enabled = !scrolled
		)
	}
}

package eu.depau.loak.di

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import eu.depau.loak.domain.manager.BottomBarScrollManager

val LocalPlatformContext = staticCompositionLocalOf<PlatformContext> {
	error("No PlatformContext provided")
}

val LocalNavStack = staticCompositionLocalOf<NavBackStack<NavKey>> {
	error("No NavBackStack provided")
}

val LocalSnackBarState = staticCompositionLocalOf<SnackbarHostState> {
	error("No SnackBarHostState provided")
}

val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope> {
	error("No SharedTransitionScope provided")
}

val LocalBottomBarScrollManager = staticCompositionLocalOf<BottomBarScrollManager> {
	error("No BottomBarScrollManager provided")
}

/**
 * this exists because if you use `sheetState.hide()` inside
 * of `onRemove` of an `OverlayScene`, then spam tap the sheet's
 * scrim, the app will become COMPLETELY unresponsive FOREVER
 *
 * why? I don't fucking know
 */
@OptIn(ExperimentalMaterial3Api::class)
val LocalSheetState = staticCompositionLocalOf<SheetState> {
	error("LocalSheetState used outside of a sheet")
}

/** Whether the queue shows as a side pane (expanded windows only). */
val LocalQueuePaneOpen = staticCompositionLocalOf<MutableState<Boolean>> {
	error("No queue pane state provided")
}

/**
 * The open player covers this part of the app: what's under it stops animating (a marquee
 * otherwise scrolls for half a minute, a playing song's bars for ever, all of it unseen).
 */
val LocalCoveredByPlayer = compositionLocalOf { false }

/**
 * A mouse or trackpad pointer is in use: always on desktop and web, on touch platforms
 * once one has moved over the app. Shows mouse-only affordances, like the refresh button.
 */
val LocalMouseInUse = compositionLocalOf { false }

/**
 * On Android Automotive, where this UI opens from the car's media app (parked only), the way
 * back to it; null elsewhere.
 */
val LocalBackToCar = staticCompositionLocalOf<(() -> Unit)?> { null }

package eu.depau.loak

import eu.depau.loak.ui.screens.alchemy.AlchemyScreen
import eu.depau.loak.ui.screens.backup.BackupCreateScreen
import eu.depau.loak.ui.screens.backup.BackupLandingScreen
import eu.depau.loak.ui.screens.backup.BackupPasswordScreen
import eu.depau.loak.ui.screens.backup.BackupQrScreen
import eu.depau.loak.ui.screens.backup.BackupRestoreScreen
import eu.depau.loak.ui.screens.backup.BackupReviewScreen
import eu.depau.loak.ui.screens.backup.BackupScanScreen
import eu.depau.loak.ui.screens.backup.BackupSession
import eu.depau.loak.ui.screens.alchemy.AskAiScreen
import eu.depau.loak.ui.screens.explore.ExploreScreen
import eu.depau.loak.ui.screens.explore.MoodScreen
import eu.depau.loak.ui.screens.explore.SoundMapScreen
import eu.depau.loak.ui.screens.discover.DiscoverScreen
import eu.depau.loak.ui.screens.discover.DiscoverSearchScreen
import eu.depau.loak.ui.screens.discover.DiscoverAlbumScreen
import eu.depau.loak.ui.screens.discover.DiscoverArtistScreen
import eu.depau.loak.ui.screens.discover.DiscoverListScreen
import eu.depau.loak.ui.screens.discover.LidarrQueueScreen
import eu.depau.loak.ui.screens.alchemy.DescribeMixScreen
import eu.depau.loak.ui.screens.alchemy.SongPathScreen
import eu.depau.loak.ui.screens.setup.WhatsNewScreen
import eu.depau.loak.ui.screens.setup.SetupFeaturesScreen
import eu.depau.loak.ui.screens.library.LibraryScreen
import eu.depau.loak.ui.screens.library.DownloadsScreen
import eu.depau.loak.ui.screens.settings.AudioMuseSettingsScreen
import eu.depau.loak.ui.screens.settings.AudioMuseConnectScreen
import eu.depau.loak.ui.screens.settings.LidarrConnectScreen
import eu.depau.loak.ui.screens.settings.LidarrSettingsScreen
import eu.depau.loak.ui.screens.settings.SettingsLidarrCustomHeadersScreen
import eu.depau.loak.ui.screens.recap.RecapScreen
import eu.depau.loak.ui.screens.history.HistoryScreen
import eu.depau.loak.ui.screens.settings.ListenBrainzSettingsScreen
import eu.depau.loak.ui.screens.settings.ListeningHistorySettingsScreen
import eu.depau.loak.ui.screens.settings.HistorySourceConnectScreen
import eu.depau.loak.ui.screens.settings.DiscoverSearchSettingsScreen
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.runtime.snapshotFlow
import eu.depau.loak.ui.navigation.ForwardHistory
import eu.depau.loak.ui.navigation.AppActions
import eu.depau.loak.di.addSentryBreadcrumb
import eu.depau.loak.ui.navigation.isOverlay
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.runtime.DisposableEffect
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import eu.depau.loak.di.LocalMouseInUse
import eu.depau.loak.ui.components.layouts.refreshNavEntryDecorator
import eu.depau.loak.util.isShortcutPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusTarget
import eu.depau.loak.ui.screens.queue.QueuePane
import eu.depau.loak.di.isExpanded
import eu.depau.loak.di.LocalQueuePaneOpen
import eu.depau.loak.di.LocalCoveredByPlayer
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import kotlinx.coroutines.CancellationException
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.Companion.detailPane
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy.Companion.listPane
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.ui.NavDisplay.popTransitionSpec
import androidx.navigation3.ui.NavDisplay.predictivePopTransitionSpec
import androidx.navigation3.ui.NavDisplay.transitionSpec
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.di.LocalBottomBarScrollManager
import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.di.LocalSharedTransitionScope
import eu.depau.loak.di.LocalSnackBarState
import eu.depau.loak.di.PlatformType
import eu.depau.loak.di.isLandscape
import eu.depau.loak.di.rememberPlatformContext
import eu.depau.loak.domain.manager.BottomBarScrollManager
import eu.depau.loak.domain.manager.ConnectivityManager
import eu.depau.loak.domain.manager.FeatureCatalog
import eu.depau.loak.domain.manager.LidarrManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.domain.manager.PermissionManager
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.components.dialogs.DialogButton
import eu.depau.loak.ui.components.dialogs.FormDialog
import eu.depau.loak.ui.components.sheets.ChangelogSheet
import eu.depau.loak.ui.components.sheets.DesktopUpdateSheet
import eu.depau.loak.ui.components.sheets.FeedbackSheet
import eu.depau.loak.ui.components.sheets.LocalFeedback
import eu.depau.loak.ui.components.sheets.rememberFeedbackController
import eu.depau.loak.ui.util.ShakeEffect
import eu.depau.loak.ui.components.snackbars.LoakSnackBar
import eu.depau.loak.ui.navigation.BottomSheetSceneStrategy
import eu.depau.loak.ui.navigation.NowPlayingSceneStrategy
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.ui.screens.album.AlbumListScreen
import eu.depau.loak.ui.screens.artist.ArtistDetailScreen
import eu.depau.loak.ui.screens.artist.ArtistListScreen
import eu.depau.loak.ui.screens.collection.CollectionDetailScreen
import eu.depau.loak.ui.screens.genre.GenreDetailScreen
import eu.depau.loak.ui.screens.genre.GenreListScreen
import eu.depau.loak.ui.screens.imageView.ImageViewScreen
import eu.depau.loak.ui.screens.home.HomeScreen
import eu.depau.loak.ui.screens.login.LoginScreen
import eu.depau.loak.ui.screens.lyrics.LyricsScreen
import eu.depau.loak.ui.screens.nowPlaying.PlaybackSpeedScreen
import eu.depau.loak.ui.screens.playlist.PlaylistListScreen
import eu.depau.loak.ui.screens.queue.QueueScreen
import eu.depau.loak.ui.screens.radio.RadioListScreen
import eu.depau.loak.ui.screens.search.SearchScreen
import eu.depau.loak.util.instanceHost
import eu.depau.loak.util.isPrivateHost
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Error
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_open_settings
import eu.depau.loak.generated.resources.notice_local_network_denied
import eu.depau.loak.generated.resources.subtitle_local_network_denied
import eu.depau.loak.generated.resources.subtitle_local_network_denied_web
import eu.depau.loak.ui.screens.settings.SettingsSoundScreen
import eu.depau.loak.ui.screens.settings.TabsScreen
import eu.depau.loak.ui.screens.settings.SettingsAboutScreen
import eu.depau.loak.ui.screens.settings.SettingsNetworkStatsScreen
import eu.depau.loak.ui.screens.settings.SettingsAppearanceScreen
import eu.depau.loak.ui.screens.settings.SettingsCustomHeadersScreen
import eu.depau.loak.ui.screens.settings.SettingsAudioMuseCustomHeadersScreen
import eu.depau.loak.ui.screens.settings.SettingsDataStorageScreen
import eu.depau.loak.ui.screens.settings.SettingsAdvancedScreen
import eu.depau.loak.ui.screens.settings.SettingsEqualiserScreen
import eu.depau.loak.ui.screens.settings.SettingsLogsScreen
import eu.depau.loak.ui.screens.settings.SettingsPlayerScreen
import eu.depau.loak.ui.screens.settings.SettingsPlaybackScreen
import eu.depau.loak.ui.screens.settings.SettingsServerScreen
import eu.depau.loak.ui.screens.settings.SettingsChangeServerScreen
import eu.depau.loak.ui.screens.settings.SettingsIntegrationsScreen
import eu.depau.loak.ui.screens.settings.SettingsScreen
import eu.depau.loak.ui.screens.settings.SettingsTranscodingScreen
import eu.depau.loak.ui.screens.share.ShareListScreen
import eu.depau.loak.ui.screens.song.SongDetailScreen
import eu.depau.loak.ui.screens.song.SongDetailSheet
import eu.depau.loak.ui.screens.song.SongListScreen
import eu.depau.loak.ui.screens.starred.StarredScreen
import eu.depau.loak.ui.components.layouts.AppNavigationRail
import eu.depau.loak.ui.theme.LoakTheme
import eu.depau.loak.ui.theme.GenreAccent
import eu.depau.loak.ui.theme.LocalGenreAccent
import eu.depau.loak.ui.components.common.LocalAvailability
import eu.depau.loak.ui.components.common.availability
import eu.depau.loak.ui.util.trackRightClicks
import eu.depau.loak.ui.util.Material3Transitions
import eu.depau.loak.ui.util.WindowChromeHost
import eu.depau.loak.ui.screens.queue.queuePaneFits
import eu.depau.loak.ui.screens.nowPlaying.LocalPlayerSheet
import eu.depau.loak.ui.screens.nowPlaying.PlayerLayer
import eu.depau.loak.ui.util.LocalRootFocus
import eu.depau.loak.ui.screens.nowPlaying.PlayerSheetState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.rememberCoroutineScope

@OptIn(ExperimentalSerializationApi::class)
private val config = SavedStateConfiguration {
	serializersModule = SerializersModule {
		polymorphic(NavKey::class) {
			subclassesOfSealed<Screen>()
		}
	}
}

/**
 * @param platform the platform's own parts, given the app's actions: on desktop, the macOS
 * menu bar and the trackpad's swipes.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalComposeUiApi::class)
@Composable
fun App(platform: @Composable (AppActions) -> Unit = {}) {
	val platformContext = rememberPlatformContext()
	val sessionManager = koinInject<SessionManager>()
	val preferenceManager = koinInject<PreferenceManager>()
	val isLoggedIn by sessionManager.isLoggedIn.collectAsStateWithLifecycle()
	val backStack = rememberNavBackStack(
		config, if (isLoggedIn) {
			Screen.Home()
		} else {
			Screen.Login
		}
	)
	val backupSession = koinInject<BackupSession>()
	LaunchedEffect(backStack) {
		snapshotFlow { Screen.Backup.Password in backStack || Screen.Backup.Review in backStack }
			.collect { reviewing -> if (!reviewing) backupSession.clear() }
	}
	// the app's chrome (rail, queue pane) waits until the login screen is gone: it stays up,
	// syncing the library, for a while after the session is already valid
	val inApp = isLoggedIn && backStack.firstOrNull() != Screen.Login
	val snackBarState = remember { SnackbarHostState() }
	val snackBarManager = koinInject<SnackBarManager>()

	LaunchedEffect(Unit) {
		snackBarManager.events.collectLatest { event ->
			val result = try {
				snackBarState.showSnackbar(
					message = event.plural?.let {
						getPluralString(it, event.args.first() as Int, *event.args.toTypedArray())
					} ?: getString(event.resource!!, *event.args.toTypedArray()),
					actionLabel = event.action?.let { getString(it) },
					duration = if (event.persistent) {
						// stays up with its dismiss X until the user acts on it
						SnackbarDuration.Indefinite
					} else {
						// Short (4 s) is the Material default; Compose extends it for users who
						// set a longer accessibility timeout
						SnackbarDuration.Short
					},
					withDismissAction = event.dismissible
				)
			} catch (e: CancellationException) {
				// replaced by a newer snackbar or the app went away
				event.onDismiss?.invoke()
				throw e
			}
			if (result == SnackbarResult.ActionPerformed) {
				// out of the player, which follows the back stack
				event.opens?.let { destination ->
					backStack.removeAll { it is Screen.NowPlaying }
					backStack.add(destination)
				}
				event.onAction?.invoke()
			} else event.onDismiss?.invoke()
		}
	}

	val density = LocalDensity.current
	val layoutDirection = LocalLayoutDirection.current
	val scrollManager = remember {
		BottomBarScrollManager(with(density) { 50.dp.toPx() })
	}
	val genreAccent = remember { GenreAccent() }

	val queuePaneOpen = remember { mutableStateOf(preferenceManager.queuePaneOpen) }
	LaunchedEffect(queuePaneOpen.value) { preferenceManager.queuePaneOpen = queuePaneOpen.value }
	val mediaPlayer = koinInject<MediaPlayerViewModel>()
	LifecycleStartEffect(mediaPlayer) {
		mediaPlayer.onUiVisibilityChanged(true)
		onStopOrDispose { mediaPlayer.onUiVisibilityChanged(false) }
	}
	// back in the foreground: check again at once whether an unreachable server is back
	val connectivity = koinInject<ConnectivityManager>()
	LifecycleStartEffect(connectivity) {
		connectivity.retry()
		onStopOrDispose {}
	}
	val offline by connectivity.offlineReason.collectAsStateWithLifecycle()
	val rootFocus = remember { FocusRequester() }
	// text fields being typed in. The key-downs of what's typed reach the shortcuts unconsumed
	var textInputs by remember { mutableIntStateOf(0) }
	val countTextInputs = remember {
		PlatformTextInputInterceptor { request, next ->
			textInputs++
			try { next.startInputMethod(request) } finally { textInputs-- }
		}
	}
	// keyboard and mouse back: the same path as Esc and the system back gesture
	val backInput = remember { DirectNavigationEventInput() }
	// the platform's dispatcher, or one of our own where there's none. Ours is provided only
	// then: provided over the platform's, it would also reach dialogs, whose back handlers
	// (the sheets') would then wait here while back goes to the dialog's own window
	val platformOwner = LocalNavigationEventDispatcherOwner.current
	val ownOwner =
		if (platformOwner == null) rememberNavigationEventDispatcherOwner(parent = null) else null
	val backDispatcher = (platformOwner ?: ownOwner!!).navigationEventDispatcher
	DisposableEffect(backDispatcher) {
		backDispatcher.addInput(backInput)
		onDispose { backDispatcher.removeInput(backInput) }
	}
	val forwardHistory = remember { ForwardHistory() }
	LaunchedEffect(backStack) {
		var old = backStack.toList()
		snapshotFlow { backStack.toList() }.collect {
			forwardHistory.onChange(old, it)
			// navigation breadcrumb: only real page changes, not overlays, and not
			// the initial entry (the login/home screen at boot isn't a "change").
			val top = it.lastOrNull()
			val oldTop = old.lastOrNull()
			if (top != null && top != oldTop && !isOverlay(top) && oldTop != null) {
				val screenName: String = (top as? Screen)?.let { it::class.simpleName }
					?: top::class.simpleName ?: "unknown"
				addSentryBreadcrumb("navigation", data = mapOf<String, Any>("to" to screenName))
			}
			old = it
		}
	}
	// Discover's tab goes with Lidarr (or its setting): don't leave the user standing in it
	val lidarr = koinInject<LidarrManager>()
	LaunchedEffect(backStack) {
		snapshotFlow { lidarr.discoverShown }.collect { shown ->
			if (!shown && backStack.firstOrNull() == Screen.Discover) backStack.apply {
				clear()
				add(Screen.Home())
			}
		}
	}
	val feedback = rememberFeedbackController()
	val actions = AppActions(backStack, backInput, forwardHistory, mediaPlayer, inApp, feedback)
	val playerScope = rememberCoroutineScope()
	val playerSheet = remember(backStack) { PlayerSheetState(playerScope, backStack, queuePaneOpen) }
	val appCovered = remember(playerSheet) { derivedStateOf { playerSheet.coversApp } }
	platform(actions)
	var mouseInUse by remember {
		mutableStateOf(platformContext.platformType.let { it == PlatformType.Desktop || it == PlatformType.Web })
	}
	LaunchedEffect(Unit) { runCatching { rootFocus.requestFocus() } }

	// On a restored (already-logged-in) session the login screen never shows, so the
	// ACCESS_LOCAL_NETWORK / Chrome Local Network Access prompt it triggers is skipped.
	// Android 16+ and Chrome need that permission to reach LAN hosts; check on startup
	// when the configured server is local. The login path handles fresh logins on its own.
	val permissionManager = koinInject<PermissionManager>()
	var localNetworkDenied by rememberSaveable { mutableStateOf(false) }
	// features this user was never shown and hasn't set up: show them once
	val featureCatalog = koinInject<FeatureCatalog>()
	LaunchedEffect(Unit) {
		if (!isLoggedIn || backStack.any { it is Screen.WhatsNew }) return@LaunchedEffect
		val new = featureCatalog.unannounced()
		if (new.isNotEmpty()) backStack.add(Screen.WhatsNew(new.map { it.id }))
	}
	LaunchedEffect(Unit) {
		if (!isLoggedIn) return@LaunchedEffect
		val platform = platformContext.platformType
		if (platform != PlatformType.Android && platform != PlatformType.Web) return@LaunchedEffect
		if (platform == PlatformType.Android && !isPrivateHost(instanceHost(sessionManager.instanceUrl))) return@LaunchedEffect
		if (!permissionManager.requestLocalNetworkPermission(sessionManager.instanceUrl)) {
			localNetworkDenied = true
		}
	}

	InterceptPlatformTextInput(countTextInputs) { SharedTransitionLayout {
		CompositionLocalProvider(
			*listOfNotNull(ownOwner?.let { LocalNavigationEventDispatcherOwner provides it })
				.toTypedArray(),
			LocalPlatformContext provides platformContext,
			LocalNavStack provides backStack,
			LocalGenreAccent provides genreAccent,
			LocalSnackBarState provides snackBarState,
			LocalSharedTransitionScope provides this@SharedTransitionLayout,
			LocalBottomBarScrollManager provides scrollManager,
			LocalQueuePaneOpen provides queuePaneOpen,
			LocalMouseInUse provides mouseInUse,
			LocalPlayerSheet provides playerSheet,
			LocalCoveredByPlayer provides appCovered.value,
			LocalRootFocus provides rootFocus,
			LocalAvailability provides availability(),
			LocalFeedback provides feedback
		) {
			LoakTheme {
				// on the parent of the app and the player: the player is drawn beside the app,
				// not in it, and focus moves into it when it's clicked (desktop)
				Box(
					Modifier
						.fillMaxSize()
						// the screenshot a feedback report carries: the app, the player and snackbars
						.then(feedback.captureModifier)
						// right-click menus open where the click was
						.trackRightClicks()
						// keyboard shortcuts on desktop (F5 / Ctrl+R refresh the screen, / and
						// Ctrl+F search, Ctrl+, opens settings, Alt+Left and Cmd+[ go back (Esc
						// already does), Alt+Right and Cmd+] go forward, Ctrl+arrows skip
						// tracks); space and the media keys control playback unless a text
						// field is being typed in. Media keys are consumed on key-down so a key
						// held down doesn't repeat-toggle.
					.focusRequester(rootFocus)
					// Esc is back, before focus handling gets it: otherwise it only clears focus and
					// nothing closes (the player, karaoke, the queue sheet). Popups (menus, sheets,
					// dialogs) get their own key events and close themselves.
					//
					// Space also runs here when the player is open: a control the user clicked
					// (the last button pressed) keeps focus and would swallow space and "press"
					// itself instead of toggling playback. Previewing lets space win over that
					// focus, like it does everywhere else in the player; typing still takes
					// precedence.
					.onPreviewKeyEvent { event ->
						when {
							event.key == Key.Escape -> {
								if (event.type == KeyEventType.KeyDown) actions.back()
								true
							}
							event.key == Key.Spacebar && playerSheet.isVisible && textInputs == 0 -> {
								if (event.type == KeyEventType.KeyDown) actions.playPause()
								true
							}
							else -> false
						}
					}
					.focusTarget()
						.onKeyEvent { event ->
							if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
							val shortcut = event.isShortcutPressed
							val key = event.key
							val action: (() -> Unit)? = when {
								key == Key.F5 || shortcut && key == Key.R -> actions::refresh
								event.isAltPressed && key == Key.DirectionLeft ||
									shortcut && key == Key.LeftBracket -> actions::back
								event.isAltPressed && key == Key.DirectionRight ||
									shortcut && key == Key.RightBracket ||
									key == Key.Forward -> actions::forward
								!inApp -> null
								// '/' by character: it's shifted on many layouts
								event.utf16CodePoint == '/'.code && textInputs == 0 ||
									shortcut && key == Key.F -> actions::search
								shortcut && key == Key.Comma -> actions::settings
								mediaPlayer.uiState.value.currentSong == null -> null
							key == Key.Spacebar && textInputs == 0 ||
								key == Key.MediaPlayPause -> actions::playPause
								key == Key.MediaPlay -> actions::play
								key == Key.MediaPause || key == Key.MediaStop -> actions::pause
								key == Key.MediaNext ||
									shortcut && key == Key.DirectionRight -> actions::next
								key == Key.MediaPrevious ||
									shortcut && key == Key.DirectionLeft -> actions::previous
								else -> null
							}
							action?.invoke()
							action != null
						}				) {
				WindowChromeHost(paneOpen = inApp && queuePaneFits() && queuePaneOpen.value) {
					Scaffold(
						modifier = Modifier
							.nestedScroll(scrollManager.connection)
							// any mouse pointer, even just hovering, turns on mouse affordances
							.pointerInput(mouseInUse) {
								if (mouseInUse) return@pointerInput
								awaitPointerEventScope {
									while (true) {
										val event = awaitPointerEvent(PointerEventPass.Initial)
										if (event.changes.any { it.type == PointerType.Mouse }) mouseInUse = true
									}
								}
							}
							// desktop mice's back and forward buttons (Android turns them into keys)
							.pointerInput(Unit) {
								if (platformContext.platformType != PlatformType.Desktop) return@pointerInput
								awaitPointerEventScope {
									var handlingNavButton = false
									while (true) {
										val event = awaitPointerEvent(PointerEventPass.Initial)
										when (event.type) {
											PointerEventType.Press -> {
												if (event.buttons.isBackPressed) {
													handlingNavButton = true
													event.changes.forEach { it.consume() }
													actions.back()
												} else if (event.buttons.isForwardPressed) {
													handlingNavButton = true
													event.changes.forEach { it.consume() }
													actions.forward()
												}
											}
											PointerEventType.Move -> {
												if (handlingNavButton) {
													event.changes.forEach { it.consume() }
												}
											}
											PointerEventType.Release -> {
												if (handlingNavButton) {
													event.changes.forEach { it.consume() }
													if (!event.buttons.isBackPressed && !event.buttons.isForwardPressed) {
														handlingNavButton = false
													}
												}
											}
										}
									}
								}
							},
						snackbarHost = {},
						contentWindowInsets = WindowInsets()
					) { contentPadding ->
						Row {
							// wider windows: the tabs move from each screen's bottom bar into a rail
							if (inApp && platformContext.isLandscape()) AppNavigationRail()
							NavDisplay(
								modifier = Modifier
									.weight(1f)
									.padding(
										start = contentPadding
											.calculateStartPadding(layoutDirection),
										end = contentPadding
											.calculateEndPadding(layoutDirection)
									)
									.fillMaxSize()
									.background(MaterialTheme.colorScheme.surface)
									// the keyboard shrinks the screens instead of panning the window
									.imePadding(),
								backStack = backStack,
								sceneStrategies = listOf(
									remember { NowPlayingSceneStrategy() },
									remember { BottomSheetSceneStrategy() },
									rememberListDetailSceneStrategy()
								),
								entryDecorators = listOf(
									rememberSaveableStateHolderNavEntryDecorator(),

									// makes it so that ViewModels get destroyed if their
									// associated screen is removed from the back stack
									//
									// this might not always be desirable, so the
									// `PersistentViewModelStoreOwner` class is used for
									// certain ViewModels to work around this
									rememberViewModelStoreNavEntryDecorator(),
									remember { refreshNavEntryDecorator() }
								),
								onBack = {
									if (backStack.size >= 2) {
										backStack.removeLastOrNull()
									}
								},
								entryProvider = entryProvider(backStack),
								sharedTransitionScope = this@SharedTransitionLayout,
								transitionSpec = {
									if (platformContext.platformType == PlatformType.Web) {
										// ponytail: instant transitions on web avoid LookaheadPass crashes & stuck layout
										ContentTransform(EnterTransition.None, ExitTransition.None)
									} else {
										Material3Transitions.SharedXAxisEnterTransition(
											density
										) togetherWith Material3Transitions.SharedXAxisExitTransition(
											density
										)
									}
								},
								popTransitionSpec = {
									if (platformContext.platformType == PlatformType.Web) {
										// ponytail: instant transitions on web avoid LookaheadPass crashes & stuck layout
										ContentTransform(EnterTransition.None, ExitTransition.None)
									} else {
										Material3Transitions.SharedXAxisPopEnterTransition(
											density
										) togetherWith Material3Transitions.SharedXAxisPopExitTransition(
											density
										)
									}
								},
								predictivePopTransitionSpec = {
									slideInHorizontally(
										animationSpec = tween(300, easing = EaseOutQuart),
										initialOffsetX = { -it }
									) togetherWith slideOutHorizontally(
										animationSpec = tween(300, easing = EaseOutQuart),
										targetOffsetX = { it }
									)
								}
							)
							AnimatedVisibility(
								// narrower windows hide it but keep it open, so it comes back when widened
								inApp && queuePaneFits() && queuePaneOpen.value,
								enter = expandHorizontally(),
								exit = shrinkHorizontally()
							) {
								QueuePane()
							}
						}
					}
				}
				// the player covers the whole window, rail and queue pane included; it draws the
				// window controls itself
				if (inApp) PlayerLayer(playerSheet)
				// version check is annoying to do on iOS
					if (preferenceManager.checkForUpdates
						&& platformContext.platformType == PlatformType.Android
					) {
						ChangelogSheet()
					} else if (preferenceManager.checkForUpdates
						&& platformContext.platformType == PlatformType.Desktop
					) {
						DesktopUpdateSheet()
					}

					feedback.request?.let {
						FeedbackSheet(
							it,
							onDismiss = feedback::close,
							onTurnOffShake = { feedback.close(); actions.about() }
						)
					}
					if (inApp && feedback.available && preferenceManager.shakeToSendFeedback) {
						ShakeEffect { feedback.open(fromShake = true) }
					}

					if (localNetworkDenied) {
						FormDialog(
							onDismissRequest = { localNetworkDenied = false },
							icon = { Icon(Icons.Outlined.Error, null) },
							title = { Text(stringResource(Res.string.notice_local_network_denied)) },
							content = {
								Text(
									stringResource(
										if (platformContext.platformType == PlatformType.Web)
											Res.string.subtitle_local_network_denied_web
										else
											Res.string.subtitle_local_network_denied
									)
								)
							},
							buttons = {
								if (platformContext.platformType != PlatformType.Web) DialogButton(
									onClick = {
										localNetworkDenied = false
										permissionManager.openPermissionsSettings()
									},
								) {
									Text(stringResource(Res.string.action_open_settings))
								}
							}
						)
					}
					// last child of the root, so snackbars always sit over the in-layout player sheet
					// (open morph, karaoke overlay). The bar-height gap rides the mini player and
					// nav bar when a screen shows them (and the snackbar's own LoakSnackBar pads the
					// nav bars and the keyboard); it drops as the player sheet opens so the snackbar
					// doesn't float above a player that covers the bars. Material3 ModalBottomSheet
					// pages render in their own window, above this host — their snackbars can't be
					// overlaid here.
					// The open player keeps the offline strip at its bottom edge: stay above it.
					val snackBarInset = if (!playerSheet.isVisible)
						scrollManager.barHeights.values.maxOrNull() ?: 0.dp
					else if (offline != null) 40.dp
					else 0.dp
					SnackbarHost(
						hostState = snackBarState,
						modifier = Modifier
							.align(Alignment.BottomCenter)
							.padding(bottom = snackBarInset)
					) { snackBarData ->
						LoakSnackBar(snackBarData = snackBarData)
					}
				}
			}
		}
	} }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3Api::class)
private fun entryProvider(
	backStack: NavBackStack<NavKey>
): (NavKey) -> (NavEntry<NavKey>) {
	val fadeSpec = ContentTransform(fadeIn(), fadeOut())

	val navtabMetadata = if (backStack.size == 1)
		transitionSpec { fadeSpec }
			.plus(popTransitionSpec { fadeSpec })
			.plus(predictivePopTransitionSpec { fadeSpec })
	else emptyMap()
	val imageViewMetadata = transitionSpec { ContentTransform(fadeIn(), ExitTransition.None) }
		.plus(popTransitionSpec { ContentTransform(EnterTransition.None, fadeOut()) })
		.plus(predictivePopTransitionSpec { ContentTransform(EnterTransition.None, fadeOut()) })

	val provider = androidx.navigation3.runtime.entryProvider<NavKey> {
		// tabs
		entry<Screen.Home>(metadata = navtabMetadata) {
			HomeScreen()
		}
		entry<Screen.Starred>(metadata = navtabMetadata) {
			StarredScreen()
		}
		entry<Screen.AlbumList>(metadata = navtabMetadata) { key ->
			AlbumListScreen(key.nested, key.listType)
		}
		entry<Screen.PlaylistList>(metadata = navtabMetadata) { key ->
			PlaylistListScreen(key.nested, key.kind)
		}
		entry<Screen.ArtistList>(metadata = navtabMetadata) { key ->
			ArtistListScreen(key.nested, key.listType)
		}
		entry<Screen.GenreList>(metadata = navtabMetadata) { key ->
			GenreListScreen(key.nested)
		}
		entry<Screen.GenreDetail> { key ->
			GenreDetailScreen(key.genreName)
		}
		entry<Screen.SongList>(metadata = navtabMetadata) { key ->
			SongListScreen(key.nested, key.listType)
		}

		entry<Screen.RadioList>(metadata = navtabMetadata) { key ->
			RadioListScreen(key.nested)
		}

		// misc
		entry<Screen.Login> {
			LoginScreen()
		}
		entry<Screen.SetupFeatures> {
			SetupFeaturesScreen()
		}
		entry<Screen.WhatsNew> { key ->
			WhatsNewScreen(key.features)
		}
		entry<Screen.ImageView>(metadata = imageViewMetadata) { key ->
			ImageViewScreen(
				coverArtId = key.coverArtId,
				title = key.title,
				sharedTransitionKey = key.sharedTransitionKey
			)
		}
		// the player itself is PlayerLayer, over the whole window; this entry only marks it open
		entry<Screen.NowPlaying>(metadata = NowPlayingSceneStrategy.player()) {}
		entry<Screen.PlaybackSpeed>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
			PlaybackSpeedScreen()
		}
		entry<Screen.CollectionDetail> { key ->
			CollectionDetailScreen(key.collectionId, key.tab)
		}
		entry<Screen.SongDetailScreen> { key ->
			SongDetailScreen(
				songId = key.songId,
				initialCoverArtId = key.coverArtId
			)
		}
		entry<Screen.SongDetailSheet>(
			metadata = { key ->
				BottomSheetSceneStrategy.bottomSheet(coverArtId = key.coverArtId)
			}
		) { key ->
			SongDetailSheet(
				songId = key.songId,
				initialCoverArtId = key.coverArtId
			)
		}
		entry<Screen.Search>(metadata = navtabMetadata) { key ->
			SearchScreen(key.nested, key.category)
		}
		entry<Screen.ShareList> {
			ShareListScreen()
		}
		entry<Screen.ArtistDetail> { key ->
			ArtistDetailScreen(key.artist)
		}

		// settings
		entry<Screen.Alchemy> {
			AlchemyScreen(it.seed)
		}
		entry<Screen.AskAI> {
			AskAiScreen(it.prompt)
		}
		entry<Screen.DescribeMix> {
			DescribeMixScreen(it.prompt)
		}
		entry<Screen.SongPath> {
			SongPathScreen()
		}
		entry<Screen.Explore>(metadata = navtabMetadata) {
			ExploreScreen()
		}
		entry<Screen.Discover>(metadata = navtabMetadata) {
			DiscoverScreen()
		}
		entry<Screen.DiscoverSearch> {
			DiscoverSearchScreen(it.query)
		}
		entry<Screen.DiscoverAlbum> { DiscoverAlbumScreen(it) }
		entry<Screen.DiscoverArtist> { DiscoverArtistScreen(it) }
		entry<Screen.DiscoverList> { DiscoverListScreen(it) }
		entry<Screen.LidarrQueue> {
			LidarrQueueScreen()
		}
		entry<Screen.Mood> {
			MoodScreen(it.mood)
		}
		entry<Screen.SoundMap> {
			SoundMapScreen()
		}
		entry<Screen.Library>(metadata = navtabMetadata) {
			LibraryScreen()
		}
		entry<Screen.Downloads> {
			DownloadsScreen(it.tab)
		}
		entry<Screen.Settings.Root>(metadata = listPane("settings")) {
			SettingsScreen()
		}
		entry<Screen.Settings.Appearance>(metadata = detailPane("settings")) {
			SettingsAppearanceScreen()
		}
		entry<Screen.Settings.Tabs>(metadata = detailPane("settings")) {
			TabsScreen()
		}
		entry<Screen.Settings.Player>(metadata = detailPane("settings")) {
			SettingsPlayerScreen()
		}
		entry<Screen.Settings.Playback>(metadata = detailPane("settings")) {
			SettingsPlaybackScreen()
		}
		entry<Screen.Settings.Server>(metadata = detailPane("settings")) {
			SettingsServerScreen()
		}
		entry<Screen.Settings.ChangeServer>(metadata = detailPane("settings")) {
			SettingsChangeServerScreen()
		}
		entry<Screen.Settings.Integrations>(metadata = detailPane("settings")) {
			SettingsIntegrationsScreen()
		}
		entry<Screen.Settings.AudioMuse>(metadata = detailPane("settings")) {
			AudioMuseSettingsScreen()
		}
		entry<Screen.Settings.AudioMuseConnect>(metadata = detailPane("settings")) {
			AudioMuseConnectScreen()
		}
		entry<Screen.Settings.AudioMuseCustomHeaders>(metadata = detailPane("settings")) {
			SettingsAudioMuseCustomHeadersScreen()
		}
		entry<Screen.Settings.Lidarr>(metadata = detailPane("settings")) {
			LidarrSettingsScreen()
		}
		entry<Screen.Settings.LidarrConnect>(metadata = detailPane("settings")) {
			LidarrConnectScreen()
		}
		entry<Screen.Settings.LidarrCustomHeaders>(metadata = detailPane("settings")) {
			SettingsLidarrCustomHeadersScreen()
		}
		entry<Screen.Recap> {
			RecapScreen()
		}
		entry<Screen.History> {
			HistoryScreen()
		}
		entry<Screen.Settings.ListenBrainz>(metadata = detailPane("settings")) {
			ListenBrainzSettingsScreen()
		}
		entry<Screen.Settings.ListeningHistory>(metadata = detailPane("settings")) {
			ListeningHistorySettingsScreen()
		}
		entry<Screen.Settings.HistorySourceConnect>(metadata = detailPane("settings")) { key ->
			HistorySourceConnectScreen(key.source)
		}
		entry<Screen.Settings.DiscoverSearch>(metadata = detailPane("settings")) {
			DiscoverSearchSettingsScreen()
		}
		entry<Screen.Settings.Sound>(metadata = detailPane("settings")) {
			SettingsSoundScreen()
		}
		entry<Screen.Settings.Advanced>(metadata = detailPane("settings")) {
			SettingsAdvancedScreen()
		}
		entry<Screen.Settings.About>(metadata = detailPane("settings")) {
			SettingsAboutScreen()
		}
		entry<Screen.Settings.DataStorage>(metadata = detailPane("settings")) {
			SettingsDataStorageScreen()
		}
		entry<Screen.Settings.CustomHeaders> {
			SettingsCustomHeadersScreen()
		}
		entry<Screen.Settings.Transcoding> {
			SettingsTranscodingScreen()
		}
		entry<Screen.Settings.NetworkStats> {
			SettingsNetworkStatsScreen()
		}
		entry<Screen.Settings.Logs> {
			SettingsLogsScreen()
		}
		entry<Screen.Settings.Equaliser> {
			SettingsEqualiserScreen()
		}

		// backup & transfer: beside the settings list when signed in, a wizard page on a
		// fresh install (where the list isn't on the stack to sit beside)
		val backupPane: (Screen.Backup) -> Map<String, Any> = {
			if (backStack.any { key -> key is Screen.Login }) emptyMap() else detailPane("settings")
		}
		entry<Screen.Settings.Backup>(metadata = detailPane("settings")) {
			BackupLandingScreen()
		}
		entry<Screen.Backup.Create>(metadata = backupPane) {
			BackupCreateScreen()
		}
		entry<Screen.Backup.Qr>(metadata = backupPane) {
			BackupQrScreen()
		}
		entry<Screen.Backup.Restore>(metadata = backupPane) {
			BackupRestoreScreen()
		}
		entry<Screen.Backup.Scan>(metadata = backupPane) {
			BackupScanScreen()
		}
		entry<Screen.Backup.Password>(metadata = backupPane) {
			BackupPasswordScreen()
		}
		entry<Screen.Backup.Review>(metadata = backupPane) {
			BackupReviewScreen()
		}
	}
	// a screen leaving the stack keeps seeing it as it was while it animates out: the tabs tell
	// from it whether they're a tab (back arrow, bottom bar, selected tab), and against the
	// destination's stack they'd flash as nested
	return { key ->
		val entry = provider(key)
		NavEntry(key, entry.contentKey, entry.metadata) {
			val inStack = key in backStack
			// what it saw last; the copy below is taken before this composition's update
			val shown = remember { mutableListOf<NavKey>() }
			SideEffect { shown.clear(); shown += backStack }
			CompositionLocalProvider(
				LocalNavStack provides if (inStack) backStack else remember { NavBackStack(*shown.toTypedArray()) },
				content = { entry.Content() }
			)
		}
	}
}

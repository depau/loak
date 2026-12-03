package eu.depau.loak.di

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

interface PlatformContext {
	val name: String
	val appVersion: String
	/** "debug", "release", "nightly", etc. — identifies the build for troubleshooting. */
	val buildVariant: String
	val sizeClass: WindowSizeClass
	val platformType: PlatformType

	/** The OS's own colors (Android's wallpaper, the desktop accent), or null where it has none. */
	@Composable
	fun systemColorScheme(isDark: Boolean): ColorScheme?
}

/** [PlatformContext.buildVariant] from the channel the build was made for. */
internal val CHANNEL_BUILD_VARIANT = when (LOAK_CHANNEL) {
	"stable" -> "release"
	"nightly" -> "nightly"
	else -> "dev"
}

@Composable
fun PlatformContext.isLandscape() = remember(sizeClass) {
	sizeClass.widthSizeClass >= WindowWidthSizeClass.Medium
}

/** Landscape tablets, desktop and web windows: the full player bar replaces the mini player. */
@Composable
fun PlatformContext.isExpanded() = remember(sizeClass) {
	sizeClass.widthSizeClass >= WindowWidthSizeClass.Expanded
}

enum class PlatformType {
	Android,
	IOS,
	Desktop,
	Web
}

@Composable
expect fun rememberPlatformContext(): PlatformContext

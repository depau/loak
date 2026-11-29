package eu.depau.loak.desktopapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.materialkolor.PaletteStyle
import com.russhwolf.settings.Settings
import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.di.PlatformContext
import eu.depau.loak.di.PlatformType
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.settings.Theme
import eu.depau.loak.domain.models.settings.ThemeMode
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.ui.screens.settings.SettingsAppearanceScreen
import eu.depau.loak.ui.theme.LoakTheme
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Where the system has no colors to follow (iOS, the web, Android before 12, a desktop with
 * no accent), the app wears Lo'ak's own Life theme, and the others and their color styles are
 * a tap away in Settings › Appearance.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3WindowSizeClassApi::class)
class AppearanceThemesTest {

	@AfterTest
	fun tearDown() {
		stopKoin()
	}

	@Test
	fun withoutSystemColorsTheDefaultIsLifeAndThemesCanBePicked() = runComposeUiTest {
		// Settings() is shared by the tests of a run
		val preferences = PreferenceManager(Settings().apply { clear() }).apply {
			themeMode = ThemeMode.Light
		}
		startKoin {
			allowOverride(true)
			modules(module { single { preferences } })
		}

		var primary = Color.Unspecified
		setContent {
			val backStack = remember { NavBackStack<NavKey>(Screen.Settings.Root, Screen.Settings.Appearance) }
			val platformContext = remember {
				object : PlatformContext {
					override val name = "desktop-test"
					override val appVersion = "test"
					override val buildVariant = "test"
					override val sizeClass = WindowSizeClass.calculateFromSize(DpSize(900.dp, 700.dp))
					override val platformType = PlatformType.Desktop
					@Composable
					override fun systemColorScheme(isDark: Boolean) = null
				}
			}
			CompositionLocalProvider(
				LocalNavStack provides backStack,
				LocalPlatformContext provides platformContext
			) {
				LoakTheme {
					primary = MaterialTheme.colorScheme.primary
					SettingsAppearanceScreen()
				}
			}
		}

		waitForIdle()
		val default = primary
		assertNotEquals(expressiveLightColorScheme().primary, default, "the stock Material purple")

		onNodeWithText("Canopy").performClick()
		waitForIdle()
		assertEquals(Theme.Canopy, preferences.theme)
		assertNotEquals(default, primary, "picking a theme recolors the app")

		onNodeWithText("Life").performClick()
		waitForIdle()
		assertEquals(default, primary, "the default is Life")

		onNodeWithText("Tonal Spot").performClick()
		waitForIdle()
		assertEquals(PaletteStyle.TonalSpot, preferences.paletteStyle(Theme.Life))
		assertNotEquals(default, primary, "picking a color style recolors the app")

		onNodeWithText("Eclipse").performClick()
		waitForIdle()
		assertEquals(PaletteStyle.TonalSpot, preferences.paletteStyle(Theme.Eclipse), "a picked style stays")
	}
}

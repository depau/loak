package eu.depau.loak.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import dev.zt64.compose.pipette.HsvColor
import dev.zt64.compose.pipette.RingColorPicker
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.di.PlatformType
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.settings.Theme
import eu.depau.loak.domain.models.settings.ThemeMode
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.option_dynamic_theming
import eu.depau.loak.generated.resources.option_enable_ratings
import eu.depau.loak.generated.resources.option_match_accent
import eu.depau.loak.generated.resources.option_match_wallpaper
import eu.depau.loak.generated.resources.option_palette_style
import eu.depau.loak.generated.resources.option_pick_color
import eu.depau.loak.generated.resources.subtitle_dynamic_theming
import eu.depau.loak.generated.resources.subtitle_enable_ratings
import eu.depau.loak.generated.resources.subtitle_match_system
import eu.depau.loak.generated.resources.title_appearance
import eu.depau.loak.generated.resources.title_colors
import eu.depau.loak.generated.resources.title_library
import eu.depau.loak.generated.resources.title_theme
import eu.depau.loak.ui.components.common.SegmentedListItemDefaults
import eu.depau.loak.ui.components.layouts.NestedTopBar
import eu.depau.loak.ui.components.layouts.NestedTopBarDefaults
import eu.depau.loak.ui.screens.settings.components.SettingsChoiceItem
import eu.depau.loak.ui.screens.settings.components.SettingsGroup
import eu.depau.loak.ui.screens.settings.components.SettingsGroupDefaults
import eu.depau.loak.ui.screens.settings.components.SettingsRadioItem
import eu.depau.loak.ui.screens.settings.components.SettingsToggleItem
import eu.depau.loak.ui.util.escapeToDismiss
import eu.depau.loak.ui.util.label
import kotlinx.collections.immutable.toImmutableList
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
fun SettingsAppearanceScreen() {
	val preferenceManager = koinInject<PreferenceManager>()
	val platformContext = LocalPlatformContext.current

	Scaffold(
		topBar = {
			NestedTopBar(
				title = { Text(stringResource(Res.string.title_appearance)) },
				navigationAction = NestedTopBarDefaults::NavigationAction
			)
		}
	) { innerPadding ->
		CompositionLocalProvider(
			LocalMinimumInteractiveComponentSize provides 0.dp
		) {
			Column(
				modifier = Modifier
					.padding(innerPadding)
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 16.dp),
				verticalArrangement = Arrangement.spacedBy(SettingsGroupDefaults.GapBetweenGroups)
			) {
				SettingsGroup(title = { Text(stringResource(Res.string.title_theme)) }) {
					// flipped often enough to deserve an inline control instead of a dialog
					SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
						ThemeMode.entries.forEachIndexed { index, mode ->
							SegmentedButton(
								shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
								onClick = { preferenceManager.themeMode = mode },
								selected = preferenceManager.themeMode == mode,
								label = { Text(stringResource(mode.title)) }
							)
						}
					}
				}

				ColorsGroup()

				SettingsGroup(title = { Text(stringResource(Res.string.title_library)) }) {
					SettingsToggleItem(
						content = { Text(stringResource(Res.string.option_dynamic_theming)) },
						supportingContent = { Text(stringResource(Res.string.subtitle_dynamic_theming)) },
						checked = preferenceManager.dynamicTheming,
						onCheckedChange = { preferenceManager.dynamicTheming = it },
						shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 2)
					)
					SettingsToggleItem(
						content = { Text(stringResource(Res.string.option_enable_ratings)) },
						supportingContent = { Text(stringResource(Res.string.subtitle_enable_ratings)) },
						checked = preferenceManager.enableRatings,
						onCheckedChange = { preferenceManager.enableRatings = it },
						shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 2)
					)
				}
			}
		}
	}
}

/**
 * Follow the system's colors, where it has any (Android's wallpaper, the desktop accent), take
 * one of Lo'ak's own themes, or pick an accent.
 */
@Composable
private fun ColorsGroup() {
	val preferenceManager = koinInject<PreferenceManager>()
	val platformContext = LocalPlatformContext.current
	val hasSystemColors = platformContext.systemColorScheme(isDark = false) != null
	// with no system colors to follow, Dynamic is Reef
	val theme = preferenceManager.theme.takeIf { it != Theme.Dynamic || hasSystemColors } ?: Theme.Reef
	val presets = Theme.entries.mapNotNull { preset -> preset.seed?.let { preset to it } }
	// the Android wallpaper scheme comes prebuilt; every other one is seeded
	val styled = theme != Theme.Dynamic || platformContext.platformType == PlatformType.Desktop
	val first = if (hasSystemColors) 1 else 0
	val rows = first + presets.size + 1 + (if (styled) 1 else 0)

	SettingsGroup(title = { Text(stringResource(Res.string.title_colors)) }) {
		if (hasSystemColors) {
			val desktop = platformContext.platformType == PlatformType.Desktop
			SettingsRadioItem(
				selected = theme == Theme.Dynamic,
				onClick = { preferenceManager.theme = Theme.Dynamic },
				content = {
					Text(stringResource(
						if (desktop) Res.string.option_match_accent else Res.string.option_match_wallpaper
					))
				},
				supportingContent = { Text(stringResource(Res.string.subtitle_match_system)) },
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = rows)
			)
		}
		presets.forEachIndexed { index, (preset, seed) ->
			SettingsRadioItem(
				selected = theme == preset,
				onClick = { preferenceManager.theme = preset },
				content = { Text(stringResource(preset.title)) },
				trailingContent = { Swatch(seed) },
				shapes = SegmentedListItemDefaults.segmentedShapes(index = first + index, count = rows)
			)
		}
		AccentPicker(
			selected = theme == Theme.Seeded,
			shapes = SegmentedListItemDefaults.segmentedShapes(
				index = first + presets.size,
				count = rows
			)
		)
		if (styled) {
			SettingsChoiceItem(
				choices = PaletteStyle.entries.toImmutableList(),
				selectedChoice = preferenceManager.paletteStyle,
				onChoiceSelected = { preferenceManager.paletteStyle = it },
				content = { Text(stringResource(Res.string.option_palette_style)) },
				label = { it.label() },
				shapes = SegmentedListItemDefaults.segmentedShapes(index = rows - 1, count = rows)
			)
		}
	}
}

@Composable
private fun Swatch(color: Color, modifier: Modifier = Modifier) {
	Box(Modifier.size(40.dp).clip(CircleShape).background(color).then(modifier))
}

/** Picks the accent hue; picking one switches to the picked color. */
@Composable
private fun AccentPicker(
	selected: Boolean,
	shapes: ListItemShapes
) {
	val preferenceManager = koinInject<PreferenceManager>()
	var expanded by remember { mutableStateOf(false) }
	val swatch = @Composable {
		Box {
			Swatch(
				HsvColor(
					hue = preferenceManager.paletteAccentH,
					saturation = 1f,
					value = 1f
				).toColor(),
				Modifier.clickable { expanded = true }
			)
			// TODO: make a proper color picker sheet
			DropdownMenu(
				expanded = expanded,
				onDismissRequest = { expanded = false },
				modifier = Modifier.escapeToDismiss { expanded = false }
			) {
				RingColorPicker(
					color = {
						HsvColor(
							hue = preferenceManager.paletteAccentH,
							saturation = 1f,
							value = 1f
						)
					},
					onColorChange = { color ->
						preferenceManager.paletteAccentH = color.hue
						preferenceManager.theme = Theme.Seeded
					}
				)
			}
		}
	}

	SettingsRadioItem(
		selected = selected,
		onClick = {
			preferenceManager.theme = Theme.Seeded
			expanded = true
		},
		shapes = shapes,
		content = { Text(stringResource(Res.string.option_pick_color)) },
		trailingContent = swatch
	)
}

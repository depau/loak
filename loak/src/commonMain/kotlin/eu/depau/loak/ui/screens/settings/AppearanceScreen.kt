package eu.depau.loak.ui.screens.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.materialkolor.dynamicColorScheme
import dev.zt64.compose.pipette.HsvColor
import dev.zt64.compose.pipette.RingColorPicker
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.di.PlatformType
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.settings.Theme
import eu.depau.loak.domain.models.settings.ThemeMode
import eu.depau.loak.domain.models.settings.isDark
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.option_color_theme
import eu.depau.loak.generated.resources.option_dynamic_theming
import eu.depau.loak.generated.resources.option_enable_ratings
import eu.depau.loak.generated.resources.option_palette_style
import eu.depau.loak.generated.resources.subtitle_dynamic_theming
import eu.depau.loak.generated.resources.subtitle_enable_ratings
import eu.depau.loak.generated.resources.theme_accent
import eu.depau.loak.generated.resources.theme_custom
import eu.depau.loak.generated.resources.theme_wallpaper
import eu.depau.loak.generated.resources.title_appearance
import eu.depau.loak.generated.resources.title_colors
import eu.depau.loak.generated.resources.title_library
import eu.depau.loak.generated.resources.title_theme
import eu.depau.loak.ui.components.common.SegmentedListItemDefaults
import eu.depau.loak.ui.components.layouts.NestedTopBar
import eu.depau.loak.ui.components.layouts.NestedTopBarDefaults
import eu.depau.loak.ui.screens.settings.components.SettingsGroup
import eu.depau.loak.ui.screens.settings.components.SettingsGroupDefaults
import eu.depau.loak.ui.screens.settings.components.SettingsToggleItem
import eu.depau.loak.ui.util.escapeToDismiss
import eu.depau.loak.ui.util.label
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
 * The color theme (the system's colors, where it has any: Android's wallpaper, the desktop
 * accent; one of Lo'ak's own themes; a picked accent) and the style its scheme is generated in.
 */
@Composable
private fun ColorsGroup() {
	val preferenceManager = koinInject<PreferenceManager>()
	val platformContext = LocalPlatformContext.current
	val desktop = platformContext.platformType == PlatformType.Desktop
	val isDark = preferenceManager.themeMode.isDark()
	val systemScheme = platformContext.systemColorScheme(isDark)
	// with no system colors to follow, Dynamic is Life
	val theme = preferenceManager.theme.takeIf { it != Theme.Dynamic || systemScheme != null } ?: Theme.Life
	// Lo'ak's main theme first
	val presets = Theme.entries.sortedByDescending { it == Theme.Life }
		.mapNotNull { preset -> preset.seed?.let { preset to it } }
	// the Android wallpaper scheme comes prebuilt; every other one is seeded
	val styled = theme != Theme.Dynamic || desktop

	SettingsGroup(title = { Text(stringResource(Res.string.title_colors)) }) {
		SwatchRow(
			label = stringResource(Res.string.option_color_theme),
			index = 0,
			count = if (styled) 2 else 1
		) {
			if (systemScheme != null) {
				SwatchItem(
					label = stringResource(if (desktop) Res.string.theme_accent else Res.string.theme_wallpaper),
					selected = theme == Theme.Dynamic,
					onClick = { preferenceManager.pickTheme(Theme.Dynamic) }
				) { schemeSwatch(systemScheme) }
			}
			presets.forEach { (preset, seed) ->
				// each in its own style, so the row tells the themes apart whatever style is picked
				val scheme = swatchScheme(seed, isDark, preset.style)
				SwatchItem(
					label = stringResource(preset.title),
					selected = theme == preset,
					onClick = { preferenceManager.pickTheme(preset) }
				) { schemeSwatch(scheme) }
			}
			AccentPicker(selected = theme == Theme.Seeded)
		}
		if (styled) {
			val seed = theme.seed ?: if (theme == Theme.Seeded) {
				preferenceManager.pickedColor.toColor()
			} else {
				// ponytail: the primary approximates the OS accent its scheme grew from; take
				// the accent itself once PlatformContext exposes it
				MaterialTheme.colorScheme.primary
			}
			SwatchRow(label = stringResource(Res.string.option_palette_style), index = 1, count = 2) {
				val picked = preferenceManager.paletteStyle(theme)
				PaletteStyle.entries.forEach { style ->
					val scheme = swatchScheme(seed, isDark, style)
					SwatchItem(
						label = style.label(),
						selected = picked == style,
						onClick = { preferenceManager.pickPaletteStyle(style) }
					) { schemeSwatch(scheme) }
				}
			}
		}
	}
}

private val PreferenceManager.pickedColor
	get() = HsvColor(hue = paletteAccentH, saturation = 1f, value = 1f)

@Composable
private fun swatchScheme(seed: Color, isDark: Boolean, style: PaletteStyle) = remember(seed, isDark, style) {
	dynamicColorScheme(
		seedColor = seed,
		isDark = isDark,
		style = style,
		specVersion = ColorSpec.SpecVersion.SPEC_2025
	)
}

/** A scheme at a glance: its primary over its tertiary and its secondary container. */
private fun DrawScope.schemeSwatch(scheme: ColorScheme) {
	drawArc(scheme.primary, startAngle = 180f, sweepAngle = 180f, useCenter = true)
	drawArc(scheme.tertiary, startAngle = 90f, sweepAngle = 90f, useCenter = true)
	drawArc(scheme.secondaryContainer, startAngle = 0f, sweepAngle = 90f, useCenter = true)
}

private val Hues = Brush.sweepGradient(List(7) { Color.hsv(it * 60f, 1f, 1f) })

/** A card of the group: [label] over swatches that scroll sideways to the card's edges. */
@Composable
private fun SwatchRow(
	label: String,
	index: Int,
	count: Int,
	content: @Composable RowScope.() -> Unit
) {
	Column(
		modifier = Modifier
			.fillMaxWidth()
			.clip(SegmentedListItemDefaults.segmentedShapes(index, count).shape)
			.background(MaterialTheme.colorScheme.surfaceContainer)
			.padding(top = 14.dp, bottom = 9.dp)
	) {
		Text(
			text = label,
			modifier = Modifier.padding(horizontal = 14.dp),
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			style = MaterialTheme.typography.labelLarge
		)
		// the items' own padding makes the 14 dp up
		Row(
			modifier = Modifier
				.selectableGroup()
				.horizontalScroll(rememberScrollState())
				.padding(start = 9.dp, top = 7.dp, end = 9.dp),
			content = content
		)
	}
}

/**
 * One choice of a [SwatchRow]: the circle [swatch] draws, ringed when selected, over its label.
 * Selected, it scrolls itself into view: a phone's row starts with the first few only.
 */
@Composable
private fun SwatchItem(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
	swatch: DrawScope.() -> Unit
) {
	val ring = MaterialTheme.colorScheme.primary
	val requester = remember { BringIntoViewRequester() }
	LaunchedEffect(selected) {
		if (!selected) return@LaunchedEffect
		withFrameNanos {} // laid out first: an item not yet placed has nowhere to scroll to
		requester.bringIntoView()
	}
	Column(
		modifier = Modifier
			.bringIntoViewRequester(requester)
			.clip(MaterialTheme.shapes.medium)
			.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
			// room for the ring
			.padding(5.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(8.dp)
	) {
		Canvas(Modifier.size(56.dp)) {
			swatch()
			if (selected) drawCircle(ring, radius = 32.dp.toPx(), style = Stroke(2.dp.toPx()))
		}
		Text(
			text = label,
			color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
			fontWeight = FontWeight.SemiBold.takeIf { selected },
			style = MaterialTheme.typography.bodySmall
		)
	}
}

/** The hue ring around the picked color: picks the accent hue; picking one switches to it. */
@Composable
private fun AccentPicker(selected: Boolean) {
	val preferenceManager = koinInject<PreferenceManager>()
	var expanded by remember { mutableStateOf(false) }
	Box {
		SwatchItem(
			label = stringResource(Res.string.theme_custom),
			selected = selected,
			onClick = {
				preferenceManager.pickTheme(Theme.Seeded)
				expanded = true
			}
		) {
			drawCircle(Hues, radius = size.minDimension * .405f, style = Stroke(size.minDimension * .19f))
			drawCircle(preferenceManager.pickedColor.toColor(), radius = size.minDimension * .31f)
		}
		// TODO: make a proper color picker sheet
		DropdownMenu(
			expanded = expanded,
			onDismissRequest = { expanded = false },
			modifier = Modifier.escapeToDismiss { expanded = false }
		) {
			RingColorPicker(
				color = { preferenceManager.pickedColor },
				onColorChange = { color ->
					preferenceManager.paletteAccentH = color.hue
					preferenceManager.theme = Theme.Seeded
				}
			)
		}
	}
}

package eu.depau.loak.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_send_feedback
import eu.depau.loak.generated.resources.info_app_version
import eu.depau.loak.generated.resources.option_check_for_updates
import eu.depau.loak.generated.resources.option_shake_to_send_feedback
import eu.depau.loak.generated.resources.subtitle_check_for_updates
import eu.depau.loak.generated.resources.subtitle_send_feedback
import eu.depau.loak.generated.resources.subtitle_send_feedback_disabled
import eu.depau.loak.generated.resources.subtitle_shake_to_send_feedback
import eu.depau.loak.generated.resources.title_about_loak
import eu.depau.loak.generated.resources.title_feedback
import eu.depau.loak.generated.resources.title_links
import eu.depau.loak.generated.resources.title_updates_privacy
import eu.depau.loak.generated.resources.title_github
import eu.depau.loak.generated.resources.title_navic
import eu.depau.loak.generated.resources.title_donate
import eu.depau.loak.generated.resources.subtitle_donate
import eu.depau.loak.generated.resources.title_website
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.di.SENTRY_BUILD_COMMIT
import eu.depau.loak.di.PlatformType
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.ui.components.common.SegmentedListItem
import eu.depau.loak.ui.components.common.SegmentedListItemDefaults
import eu.depau.loak.ui.components.dialogs.LinkConfirmationDialog
import eu.depau.loak.ui.components.sheets.sendFeedbackAction
import eu.depau.loak.ui.components.layouts.NestedTopBar
import eu.depau.loak.ui.components.layouts.NestedTopBarDefaults
import eu.depau.loak.ui.screens.settings.components.SettingsGroup
import eu.depau.loak.ui.screens.settings.components.SettingsGroupDefaults
import eu.depau.loak.ui.screens.settings.components.SettingsNavItem
import eu.depau.loak.ui.screens.settings.components.SettingsToggleItem

@Composable
fun SettingsAboutScreen() {
	val preferenceManager = koinInject<PreferenceManager>()
	val sendFeedback = sendFeedbackAction()

	@Suppress("DEPRECATION")
	val clipboard = LocalClipboardManager.current
	val platformContext = LocalPlatformContext.current
	var linkToOpen by rememberSaveable { mutableStateOf<String?>(null) }

	Scaffold(
		topBar = {
			NestedTopBar(
				title = { Text(stringResource(Res.string.title_about_loak)) },
				navigationAction = NestedTopBarDefaults::NavigationAction
			)
		}
	) { innerPadding ->
		Column(
			modifier = Modifier
				.padding(innerPadding)
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 16.dp),
			verticalArrangement = Arrangement.spacedBy(SettingsGroupDefaults.GapBetweenGroups)
		) {
			SettingsGroup {
			val text = buildString {
				append(platformContext.name + "\n")
				append(stringResource(Res.string.info_app_version, platformContext.appVersion))
				append("\n")
				append("Build: ${platformContext.buildVariant}")
				append("\n")
				append("Commit: $SENTRY_BUILD_COMMIT")
			}
				SegmentedListItem(
					onClick = { clipboard.setText(AnnotatedString(text)) },
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 1),
					content = { Text(text) }
				)
			}

			SettingsGroup(title = { Text(stringResource(Res.string.title_updates_privacy)) }) {
				// Android and desktop check here; iOS and web are updated by their distribution.
				val updates = platformContext.platformType == PlatformType.Android
					|| platformContext.platformType == PlatformType.Desktop
				val count = if (updates) 2 else 1
				if (updates) {
					SettingsToggleItem(
						content = { Text(stringResource(Res.string.option_check_for_updates)) },
						supportingContent = { Text(stringResource(Res.string.subtitle_check_for_updates)) },
						checked = preferenceManager.checkForUpdates,
						onCheckedChange = { preferenceManager.checkForUpdates = it },
						shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = count)
					)
				}
				CrashReportingItem(SegmentedListItemDefaults.segmentedShapes(index = count - 1, count = count))
			}

			SettingsGroup(title = { Text(stringResource(Res.string.title_feedback)) }) {
				// phones only: a laptop or a browser tab has nothing to shake
				val shake = platformContext.platformType == PlatformType.Android
					|| platformContext.platformType == PlatformType.IOS
				val count = if (shake) 2 else 1
				SettingsNavItem(
					onClick = { sendFeedback?.invoke() },
					enabled = sendFeedback != null,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = count),
					content = { Text(stringResource(Res.string.action_send_feedback)) },
					supportingContent = {
						Text(stringResource(
							if (sendFeedback != null) Res.string.subtitle_send_feedback
							else Res.string.subtitle_send_feedback_disabled
						))
					}
				)
				if (shake) {
					SettingsToggleItem(
						checked = preferenceManager.shakeToSendFeedback,
						onCheckedChange = { preferenceManager.shakeToSendFeedback = it },
						enabled = sendFeedback != null,
						content = { Text(stringResource(Res.string.option_shake_to_send_feedback)) },
						supportingContent = { Text(stringResource(Res.string.subtitle_shake_to_send_feedback)) },
						shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 2)
					)
				}
			}

			SettingsGroup(title = { Text(stringResource(Res.string.title_links)) }) {
				SettingsNavItem(
					onClick = { linkToOpen = "https://loak.app" },
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 4),
					content = { Text(stringResource(Res.string.title_website)) },
					supportingContent = { Text("loak.app") }
				)
				SettingsNavItem(
					onClick = { linkToOpen = "https://depau.eu/donate/" },
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 4),
					content = { Text(stringResource(Res.string.title_donate)) },
					supportingContent = { Text(stringResource(Res.string.subtitle_donate)) }
				)
				SettingsNavItem(
					onClick = { linkToOpen = "https://github.com/loakapp/loak" },
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 2, count = 4),
					content = { Text(stringResource(Res.string.title_github)) },
					supportingContent = { Text("github.com/loakapp/loak") }
				)
				SettingsNavItem(
					onClick = { linkToOpen = "https://github.com/ssalggnikool/Navic" },
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 3, count = 4),
					content = { Text(stringResource(Res.string.title_navic)) }
				)
			}
		}
	}

	if (linkToOpen != null) {
		LinkConfirmationDialog(
			linkToOpen = linkToOpen!!,
			onDismissRequest = { linkToOpen = null }
		)
	}
}

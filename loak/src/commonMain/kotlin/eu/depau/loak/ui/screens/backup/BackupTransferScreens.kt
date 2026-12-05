package eu.depau.loak.ui.screens.backup

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.dropUnlessResumed
import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.domain.backup.BackupFormat
import eu.depau.loak.domain.backup.BackupManager
import eu.depau.loak.domain.backup.BackupPart
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_backup_hide_qr
import eu.depau.loak.generated.resources.action_backup_save_file_button
import eu.depau.loak.generated.resources.action_backup_save_file_instead
import eu.depau.loak.generated.resources.action_backup_show_qr
import eu.depau.loak.generated.resources.action_cancel
import eu.depau.loak.generated.resources.action_hide_password
import eu.depau.loak.generated.resources.action_show_password
import eu.depau.loak.generated.resources.error_backup_save_failed
import eu.depau.loak.generated.resources.error_backup_prepare_failed
import eu.depau.loak.generated.resources.info_backup_never_included
import eu.depau.loak.generated.resources.info_backup_password_unprotected
import eu.depau.loak.generated.resources.info_backup_qr_no_signins
import eu.depau.loak.generated.resources.info_backup_qr_scan
import eu.depau.loak.generated.resources.info_backup_qr_signins
import eu.depau.loak.generated.resources.info_backup_qr_too_big
import eu.depau.loak.generated.resources.info_backup_transfer
import eu.depau.loak.generated.resources.label_backup_password_optional
import eu.depau.loak.generated.resources.label_backup_working
import eu.depau.loak.generated.resources.subtitle_backup_save_file
import eu.depau.loak.generated.resources.subtitle_backup_show_qr
import eu.depau.loak.generated.resources.subtitle_create_backup
import eu.depau.loak.generated.resources.subtitle_restore_backup
import eu.depau.loak.generated.resources.title_backup_file_settings
import eu.depau.loak.generated.resources.title_backup_file_signins
import eu.depau.loak.generated.resources.title_backup_qr_signins
import eu.depau.loak.generated.resources.title_backup_qr_too_big
import eu.depau.loak.generated.resources.title_backup_save_file
import eu.depau.loak.generated.resources.title_backup_show_qr
import eu.depau.loak.generated.resources.title_backup_transfer
import eu.depau.loak.generated.resources.title_backup_what_to_transfer
import eu.depau.loak.generated.resources.title_create_backup
import eu.depau.loak.generated.resources.title_restore_backup
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Description
import eu.depau.loak.icons.outlined.FileSave
import eu.depau.loak.icons.outlined.Password
import eu.depau.loak.icons.outlined.QrCode
import eu.depau.loak.icons.outlined.SettingsBackupRestore
import eu.depau.loak.icons.outlined.Visibility
import eu.depau.loak.icons.outlined.VisibilityOff
import eu.depau.loak.icons.outlined.Warning
import eu.depau.loak.ui.components.common.SegmentedListItem
import eu.depau.loak.ui.components.common.SegmentedListItemDefaults
import eu.depau.loak.ui.components.sheets.ModalBottomSheet
import eu.depau.loak.ui.components.sheets.redactInFeedbackScreenshot
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.ui.screens.settings.SettingsScaffold
import eu.depau.loak.ui.screens.settings.components.SettingsGroup
import eu.depau.loak.ui.screens.settings.components.SettingsNavItem
import eu.depau.loak.ui.screens.settings.components.SettingsGroupDefaults
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Settings › Backup & transfer: Restore first, Create second. */
@Composable
fun BackupLandingScreen() {
	val backStack = LocalNavStack.current
	val session = koinInject<BackupSession>()
	SettingsScaffold(stringResource(Res.string.title_backup_transfer)) {
		Text(
			stringResource(Res.string.info_backup_transfer),
			style = MaterialTheme.typography.bodyMedium,
			modifier = Modifier.padding(horizontal = 12.dp)
		)
		SettingsGroup {
			SettingsNavItem(
				onClick = dropUnlessResumed { backStack.add(Screen.Backup.Restore) },
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 2),
				leadingContent = { Icon(Icons.Outlined.SettingsBackupRestore, null) },
				supportingContent = { Text(stringResource(Res.string.subtitle_restore_backup)) }
			) { Text(stringResource(Res.string.title_restore_backup)) }
			SettingsNavItem(
				onClick = dropUnlessResumed {
					session.createParts = BackupPart.defaults
					backStack.add(Screen.Backup.Create)
				},
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 2),
				leadingContent = { Icon(Icons.Outlined.QrCode, null) },
				supportingContent = { Text(stringResource(Res.string.subtitle_create_backup)) }
			) { Text(stringResource(Res.string.title_create_backup)) }
		}
	}
}

/**
 * What to transfer, and the two ways to hand it over. The selection lives in
 * [BackupSession], so the QR page can fall back to a file without dropping any of it.
 */
@Composable
fun BackupCreateScreen() {
	val backStack = LocalNavStack.current
	val session = koinInject<BackupSession>()
	var sheetOpen by rememberSaveable { mutableStateOf(false) }
	val parts = session.createParts

	SettingsScaffold(stringResource(Res.string.title_create_backup)) {
		SettingsGroup(title = { Text(stringResource(Res.string.title_backup_what_to_transfer)) }) {
			BackupPart.entries.forEachIndexed { index, part ->
				SegmentedListItem(
					onClick = {
						session.createParts = if (part in parts) parts - part else parts + part
					},
					shapes = SegmentedListItemDefaults.segmentedShapes(
						index = index,
						count = BackupPart.entries.size
					),
					leadingContent = { Icon(part.icon, null) },
					trailingContent = { Checkbox(checked = part in parts, onCheckedChange = null) },
					supportingContent = { Text(part.subtitle()) }
				) { Text(part.title()) }
			}
		}
		SettingsGroup {
			SettingsNavItem(
				onClick = dropUnlessResumed { backStack.add(Screen.Backup.Qr) },
				enabled = parts.isNotEmpty(),
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 2),
				leadingContent = { Icon(Icons.Outlined.QrCode, null) },
				supportingContent = { Text(stringResource(Res.string.subtitle_backup_show_qr)) }
			) { Text(stringResource(Res.string.title_backup_show_qr)) }
			SettingsNavItem(
				onClick = { sheetOpen = true },
				enabled = parts.isNotEmpty(),
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 2),
				leadingContent = { Icon(Icons.Outlined.FileSave, null) },
				supportingContent = { Text(stringResource(Res.string.subtitle_backup_save_file)) }
			) { Text(stringResource(Res.string.title_backup_save_file)) }
		}
		Text(
			stringResource(Res.string.info_backup_never_included),
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			modifier = Modifier.padding(horizontal = 12.dp)
		)
	}

	if (sheetOpen) SaveBackupFileSheet(onDismiss = { sheetOpen = false })
}

/**
 * The QR code, concealed until the user shows it: the code is only drawn while shown, so
 * nothing of the backup is on screen, in a screenshot or in the feedback capture before
 * that, and it goes back under cover when the app leaves the foreground.
 */
@Composable
fun BackupQrScreen() {
	val backStack = LocalNavStack.current
	val session = koinInject<BackupSession>()
	val manager = koinInject<BackupManager>()
	val parts = session.createParts
	var code by remember { mutableStateOf<String?>(null) }
	var prepared by remember { mutableStateOf(false) }
	var failed by remember { mutableStateOf(false) }
	var tooBig by remember { mutableStateOf(false) }
	var tooBigDialog by remember { mutableStateOf(false) }
	var hasSignIns by remember { mutableStateOf(false) }
	var shown by remember { mutableStateOf(false) }
	var sheetOpen by rememberSaveable { mutableStateOf(false) }
	val qrOpacity by animateFloatAsState(if (shown) 1f else 0f, tween(150), label = "QR reveal")

	LaunchedEffect(parts) {
		try {
			val snapshot = manager.snapshot(parts)
			hasSignIns = snapshot.hasSignIns
			// null: more than a QR code can carry; the page then offers the file, with everything selected
			code = withContext(Dispatchers.Default) { BackupFormat.toQr(snapshot) }
			tooBig = code == null
			tooBigDialog = tooBig
		} catch (e: CancellationException) {
			throw e
		} catch (_: Throwable) {
			failed = true
		}
		prepared = true
	}
	LifecycleStartEffect(Unit) { onStopOrDispose { shown = false } }

	SettingsScaffold(stringResource(Res.string.title_backup_show_qr)) {
		if (failed) {
			BackupBanner(
				text = stringResource(Res.string.error_backup_prepare_failed),
				tone = BackupBannerTone.Error,
				icon = Icons.Outlined.Warning
			)
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
				TextButton(onClick = { sheetOpen = true }) {
					Text(stringResource(Res.string.action_backup_save_file_instead))
				}
			}
			return@SettingsScaffold
		}
		val banner = @Composable {
			BackupBanner(
				text = stringResource(
					if (hasSignIns) Res.string.info_backup_qr_signins else Res.string.info_backup_qr_no_signins
				),
				tone = if (hasSignIns) BackupBannerTone.Error else BackupBannerTone.Neutral,
				icon = if (hasSignIns) Icons.Outlined.Warning else null,
				title = if (hasSignIns) stringResource(Res.string.title_backup_qr_signins) else null
			)
		}
		val card = @Composable { modifier: Modifier ->
			Surface(
				modifier = modifier,
				shape = MaterialTheme.shapes.largeIncreased,
				color = MaterialTheme.colorScheme.surfaceContainer
			) {
				Column(
					modifier = Modifier.padding(16.dp),
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.spacedBy(16.dp)
				) {
					// as wide as the card allows, and short enough to see whole in landscape
					val windowHeight = with(LocalDensity.current) {
						LocalWindowInfo.current.containerSize.height.toDp()
					}
					Box(
						Modifier
							.widthIn(max = (windowHeight - 120.dp).coerceIn(160.dp, 480.dp))
							.fillMaxWidth()
							.aspectRatio(1f)
							.clip(MaterialTheme.shapes.medium)
							.background(Color.White),
						contentAlignment = Alignment.Center
					) {
						val text = code
						if (shown && text != null) {
							BackupQrCode(
								text = text,
								modifier = Modifier.fillMaxSize().alpha(qrOpacity).redactInFeedbackScreenshot()
							)
						} else {
							ConcealedQrCode(Modifier.fillMaxSize())
							if (!prepared) CircularProgressIndicator()
						}
					}
					when {
						tooBig -> {
							Text(
								stringResource(Res.string.info_backup_qr_too_big),
								style = MaterialTheme.typography.bodyMedium,
								color = MaterialTheme.colorScheme.onSurfaceVariant
							)
							Button(onClick = { sheetOpen = true }, modifier = Modifier.fillMaxWidth()) {
								Text(stringResource(Res.string.title_backup_save_file))
							}
						}
						shown -> FilledTonalButton(
							onClick = { shown = false },
							modifier = Modifier.fillMaxWidth()
						) { Text(stringResource(Res.string.action_backup_hide_qr)) }
						else -> Button(
							onClick = { shown = true },
							modifier = Modifier.fillMaxWidth(),
							enabled = prepared
						) { Text(stringResource(Res.string.action_backup_show_qr)) }
					}
				}
			}
		}
		val hints = @Composable { arrangement: Arrangement.Horizontal ->
			Text(
				stringResource(Res.string.info_backup_qr_scan),
				style = MaterialTheme.typography.bodyMedium,
				modifier = Modifier.padding(horizontal = 12.dp)
			)
			if (!tooBig) {
				Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement) {
					TextButton(onClick = { sheetOpen = true }) {
						Text(stringResource(Res.string.action_backup_save_file_instead))
					}
				}
			}
		}
		val gap = Arrangement.spacedBy(SettingsGroupDefaults.GapBetweenGroups)
		BoxWithConstraints(Modifier.fillMaxWidth()) {
			if (maxWidth >= 600.dp) {
				Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
					card(Modifier.weight(1f))
					Column(Modifier.weight(1f), verticalArrangement = gap) {
						banner()
						hints(Arrangement.Start)
					}
				}
			} else {
				Column(verticalArrangement = gap) {
					banner()
					card(Modifier.fillMaxWidth())
					hints(Arrangement.Center)
				}
			}
		}
	}

	// said once; after that the page itself offers the file, with everything still selected
	if (tooBigDialog && !sheetOpen) {
		AlertDialog(
			onDismissRequest = { tooBigDialog = false },
			icon = { Icon(Icons.Outlined.QrCode, null) },
			title = { Text(stringResource(Res.string.title_backup_qr_too_big)) },
			text = { Text(stringResource(Res.string.info_backup_qr_too_big)) },
			confirmButton = {
				TextButton(onClick = { tooBigDialog = false; sheetOpen = true }) {
					Text(stringResource(Res.string.title_backup_save_file))
				}
			},
			dismissButton = {
				TextButton(onClick = { backStack.removeLastOrNull() }) {
					Text(stringResource(Res.string.action_cancel))
				}
			}
		)
	}

	if (sheetOpen) SaveBackupFileSheet(onDismiss = { sheetOpen = false })
}

/**
 * Save what Create has selected as a file, with an optional password. Dismissing the
 * chooser is not a failure: the sheet just stays open.
 */
@Composable
private fun SaveBackupFileSheet(onDismiss: () -> Unit) {
	val session = koinInject<BackupSession>()
	val manager = koinInject<BackupManager>()
	val files = rememberBackupFiles()
	val scope = rememberCoroutineScope()
	val parts = session.createParts
	val summary = BackupPart.entries.filter { it in parts }.map { it.title() }
	val password = remember { TextFieldState() }
	var passwordShown by remember { mutableStateOf(false) }
	var saving by remember { mutableStateOf(false) }
	var failed by remember { mutableStateOf(false) }
	val saveFailed = stringResource(Res.string.error_backup_save_failed)
	// a password protects the file, so say what the file holds without one
	val signIns by produceState(false, parts) {
		value = manager.snapshot(parts.intersect(setOf(BackupPart.SERVER, BackupPart.INTEGRATIONS))).hasSignIns
	}
	val fileName = remember {
		val date = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
		"loak-backup-$date.loakbackup"
	}

	ModalBottomSheet(
		onDismissRequest = { if (!saving) onDismiss() },
		sheetTitle = stringResource(Res.string.title_backup_save_file)
	) {
		Column(
			modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp)
		) {
			Text(
				stringResource(Res.string.title_backup_save_file),
				style = MaterialTheme.typography.titleLarge
			)
			SettingsGroup {
				SegmentedListItem(
					onClick = {},
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 1),
					leadingContent = { Icon(Icons.Outlined.Description, null) },
					supportingContent = { Text(summary.joinToString(", ")) }
				) {
					Text(
						stringResource(
							if (signIns) Res.string.title_backup_file_signins
							else Res.string.title_backup_file_settings
						)
					)
				}
			}
			OutlinedSecureTextField(
				state = password,
				modifier = Modifier.fillMaxWidth().redactInFeedbackScreenshot(),
				label = { Text(stringResource(Res.string.label_backup_password_optional)) },
				leadingIcon = { Icon(Icons.Outlined.Password, null) },
				trailingIcon = {
					IconButton(onClick = { passwordShown = !passwordShown }) {
						Icon(
							if (passwordShown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
							stringResource(
								if (passwordShown) Res.string.action_hide_password
								else Res.string.action_show_password
							)
						)
					}
				},
				textObfuscationMode = if (passwordShown) TextObfuscationMode.Visible
				else TextObfuscationMode.RevealLastTyped,
				keyboardOptions = KeyboardOptions(
					autoCorrectEnabled = false,
					keyboardType = KeyboardType.Password
				),
				supportingText = if (signIns && password.text.isEmpty()) {
					{ Text(stringResource(Res.string.info_backup_password_unprotected)) }
				} else null,
				enabled = !saving
			)
			if (failed) {
				BackupBanner(
					text = saveFailed,
					tone = BackupBannerTone.Error,
					icon = Icons.Outlined.Warning
				)
			}
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
				TextButton(onClick = onDismiss, enabled = !saving) {
					Text(stringResource(Res.string.action_cancel))
				}
				Button(
					enabled = !saving,
					onClick = {
						scope.launch {
							saving = true
							failed = false
							try {
								val snapshot = manager.snapshot(parts)
								val passphrase = password.text.toString()
								val bytes = withContext(Dispatchers.Default) {
									BackupFormat.encode(snapshot, passphrase)
								}
								// false: the user chose nothing to save to
								if (files.save(fileName, bytes)) onDismiss() else saving = false
							} catch (e: CancellationException) {
								throw e
							} catch (_: Throwable) {
								failed = true
								saving = false
							}
						}
					}
				) {
					Text(
						stringResource(
							if (saving) Res.string.label_backup_working
							else Res.string.action_backup_save_file_button
						)
					)
				}
			}
		}
	}
}

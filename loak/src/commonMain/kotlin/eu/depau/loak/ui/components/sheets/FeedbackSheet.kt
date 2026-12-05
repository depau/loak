package eu.depau.loak.ui.components.sheets

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.depau.loak.di.sanitizeSentryText
import eu.depau.loak.di.sendSentryFeedback
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_cancel
import eu.depau.loak.generated.resources.action_send
import eu.depau.loak.generated.resources.action_send_feedback
import eu.depau.loak.generated.resources.hint_feedback_message
import eu.depau.loak.generated.resources.action_turn_off_shake_feedback
import eu.depau.loak.generated.resources.info_feedback_diagnostics
import eu.depau.loak.generated.resources.notice_feedback_sent
import eu.depau.loak.generated.resources.option_feedback_email
import eu.depau.loak.generated.resources.option_include_logs
import eu.depau.loak.generated.resources.option_include_screenshot
import eu.depau.loak.generated.resources.subtitle_feedback_email
import eu.depau.loak.generated.resources.subtitle_include_logs
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Feedback
import eu.depau.loak.ui.components.common.SegmentedListItemDefaults
import eu.depau.loak.ui.screens.settings.components.SettingsGroup
import eu.depau.loak.ui.screens.settings.components.SettingsToggleItem
import eu.depau.loak.ui.util.encodeToPng
import eu.depau.loak.util.Logger
import eu.depau.loak.util.RecentLogs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.coroutines.cancellation.CancellationException

data class FeedbackRequest(val screenshot: ImageBitmap?, val fromShake: Boolean)

/** Opens the feedback sheet; captures the screen through [layer] only while opening it. */
class FeedbackController(
	private val layer: GraphicsLayer,
	private val scope: CoroutineScope,
	private val preferences: PreferenceManager,
) {
	var request by mutableStateOf<FeedbackRequest?>(null)
		private set
	private var capturing by mutableStateOf(false)

	val available get() = preferences.crashReportingEnabled

	/** On the root of what the screenshot shows; draws through the layer only during a capture. */
	val captureModifier: Modifier = Modifier.drawWithContent {
		if (capturing) {
			layer.record { this@drawWithContent.drawContent() }
			drawLayer(layer)
		} else drawContent()
	}

	/** Draw secrets on screen, but never into the layer attached to a feedback report. */
	internal val redactCaptureModifier = Modifier.drawWithContent {
		if (!capturing) drawContent()
	}

	fun open(fromShake: Boolean = false) {
		if (request != null || capturing || !available) return
		capturing = true
		scope.launch {
			var screenshot: ImageBitmap? = null
			try {
				// at least one frame drawn into the layer
				withFrameNanos {}
				withFrameNanos {}
				screenshot = layer.toImageBitmap()
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.w("Feedback", "screenshot failed", e)
			} finally {
				capturing = false
			}
			request = FeedbackRequest(screenshot, fromShake)
		}
	}

	fun close() {
		request = null
	}
}

/** Null outside the app's own composition (screens composed alone, in tests). */
val LocalFeedback = staticCompositionLocalOf<FeedbackController?> { null }

@Composable
internal fun Modifier.redactInFeedbackScreenshot(): Modifier =
	then(LocalFeedback.current?.redactCaptureModifier ?: Modifier)

/** Opens the feedback sheet; null while feedback is unavailable, so menus leave it out. */
@Composable
fun sendFeedbackAction(): (() -> Unit)? =
	LocalFeedback.current?.takeIf { it.available }?.let { feedback -> { feedback.open() } }

/** A top-right menu's Send feedback item; nothing while feedback is unavailable. */
@Composable
fun FeedbackMenuItem(onDismiss: () -> Unit) {
	val send = sendFeedbackAction() ?: return
	DropdownMenuItem(
		text = { Text(stringResource(Res.string.action_send_feedback)) },
		leadingIcon = { Icon(Icons.Outlined.Feedback, null) },
		onClick = { onDismiss(); send() }
	)
}

/** An options sheet's Send feedback group, when it was opened from a top-right ⋮. */
@Composable
fun FeedbackSheetRow(onSendFeedback: (() -> Unit)?, onDismissRequest: () -> Unit) {
	if (onSendFeedback == null) return
	SheetRows(listOf(
		SheetRow(stringResource(Res.string.action_send_feedback), Icons.Outlined.Feedback, {
			onDismissRequest()
			onSendFeedback()
		})
	))
}

@Composable
fun rememberFeedbackController(): FeedbackController {
	val layer = rememberGraphicsLayer()
	val scope = rememberCoroutineScope()
	val preferences = koinInject<PreferenceManager>()
	return remember(layer, scope, preferences) { FeedbackController(layer, scope, preferences) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedbackSheet(request: FeedbackRequest, onDismiss: () -> Unit, onTurnOffShake: () -> Unit) {
	val snackBars = koinInject<SnackBarManager>()
	val message = rememberTextFieldState()
	val email = rememberTextFieldState()
	var includeScreenshot by remember { mutableStateOf(true) }
	var includeLogs by remember { mutableStateOf(true) }
	val title = stringResource(Res.string.action_send_feedback)
	val canSend = message.text.isNotBlank() && email.text.let { it.isBlank() || '@' in it }

	fun send() {
		val text = message.text.toString().trim()
		val contact = email.text.toString().trim().ifBlank { null }
		val screenshot = request.screenshot?.takeIf { includeScreenshot }
		val withLogs = includeLogs
		onDismiss()
		// the snackbar manager's scope outlives the sheet
		snackBars.launch {
			withContext(Dispatchers.Default) {
				sendSentryFeedback(
					text, contact, screenshot?.encodeToPng(),
					RecentLogs.snapshot().sanitizeSentryText().takeIf { withLogs }
				)
			}
			snackBars.notify(Res.string.notice_feedback_sent)
		}
	}

	ModalBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = rememberBottomSheetState(SheetValue.Expanded),
		sheetTitle = title
	) {
		Column(
			Modifier
				.fillMaxWidth()
				.verticalScroll(rememberScrollState())
				.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp)
		) {
			Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 8.dp))
			OutlinedTextField(
				state = message,
				modifier = Modifier.fillMaxWidth(),
				placeholder = { Text(stringResource(Res.string.hint_feedback_message)) },
				inputTransformation = InputTransformation.maxLength(4096),
				lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 4)
			)
			OutlinedTextField(
				state = email,
				modifier = Modifier.fillMaxWidth(),
				label = { Text(stringResource(Res.string.option_feedback_email)) },
				supportingText = { Text(stringResource(Res.string.subtitle_feedback_email)) },
				lineLimits = TextFieldLineLimits.SingleLine,
				keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email)
			)
			SettingsGroup {
				val screenshot = request.screenshot
				val count = if (screenshot != null) 2 else 1
				if (screenshot != null) SettingsToggleItem(
					checked = includeScreenshot,
					onCheckedChange = { includeScreenshot = it },
					leadingContent = {
						Image(
							screenshot, null,
							Modifier
								.height(48.dp)
								.aspectRatio(screenshot.width.toFloat() / screenshot.height)
								.clip(RoundedCornerShape(8.dp)),
							contentScale = ContentScale.Fit
						)
					},
					content = { Text(stringResource(Res.string.option_include_screenshot)) },
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = count)
				)
				SettingsToggleItem(
					checked = includeLogs,
					onCheckedChange = { includeLogs = it },
					supportingContent = { Text(stringResource(Res.string.subtitle_include_logs)) },
					content = { Text(stringResource(Res.string.option_include_logs)) },
					shapes = SegmentedListItemDefaults.segmentedShapes(index = count - 1, count = count)
				)
			}
			Text(
				stringResource(Res.string.info_feedback_diagnostics),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.padding(horizontal = 8.dp)
			)
			if (request.fromShake) {
				TextButton(onClick = onTurnOffShake, modifier = Modifier.align(Alignment.CenterHorizontally)) {
					Text(stringResource(Res.string.action_turn_off_shake_feedback))
				}
			}
			Row(
				Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
			) {
				TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
				Button(onClick = ::send, enabled = canSend) { Text(stringResource(Res.string.action_send)) }
			}
		}
	}
}

package eu.depau.loak.ui.screens.playlist.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import eu.depau.loak.domain.manager.AudioMuseManager
import eu.depau.loak.domain.manager.AudioMuseRadio
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.domain.models.DomainPlaylist
import eu.depau.loak.domain.repositories.AudioMuseRepository
import eu.depau.loak.domain.repositories.RadioException
import eu.depau.loak.domain.repositories.RadioNameTakenException
import eu.depau.loak.domain.repositories.RadioNames
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_cancel
import eu.depau.loak.generated.resources.action_delete
import eu.depau.loak.generated.resources.action_delete_radio
import eu.depau.loak.generated.resources.action_fewer_songs
import eu.depau.loak.generated.resources.action_more_songs
import eu.depau.loak.generated.resources.action_save
import eu.depau.loak.generated.resources.info_delete_radio
import eu.depau.loak.generated.resources.info_radio_paused_switch
import eu.depau.loak.generated.resources.info_radio_rename_owner
import eu.depau.loak.generated.resources.info_songs_per_refresh
import eu.depau.loak.generated.resources.info_variety_adventurous
import eu.depau.loak.generated.resources.info_variety_balanced
import eu.depau.loak.generated.resources.info_variety_focused
import eu.depau.loak.generated.resources.label_adventurous
import eu.depau.loak.generated.resources.label_balanced
import eu.depau.loak.generated.resources.label_focused
import eu.depau.loak.generated.resources.label_name
import eu.depau.loak.generated.resources.label_paused
import eu.depau.loak.generated.resources.label_songs_count
import eu.depau.loak.generated.resources.label_variety
import eu.depau.loak.generated.resources.label_variety_adventurous
import eu.depau.loak.generated.resources.label_variety_balanced
import eu.depau.loak.generated.resources.label_variety_focused
import eu.depau.loak.generated.resources.notice_radio_saved
import eu.depau.loak.generated.resources.title_delete_radio
import eu.depau.loak.generated.resources.title_edit_radio
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Add
import eu.depau.loak.icons.outlined.Delete
import eu.depau.loak.icons.outlined.Error
import eu.depau.loak.icons.outlined.Remove
import eu.depau.loak.ui.components.common.Switch
import eu.depau.loak.ui.components.dialogs.DialogButton
import eu.depau.loak.ui.components.dialogs.FormDialog
import eu.depau.loak.ui.components.sheets.ModalBottomSheet
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** AudioMuse-AI's temperature in three steps: what the radio card says and the sheet sets. */
enum class Variety(
	val temperature: Double,
	val label: StringResource,
	/** Lowercase, inside a sentence. */
	val word: StringResource,
	val info: StringResource
) {
	Focused(
		0.2, Res.string.label_focused, Res.string.label_variety_focused,
		Res.string.info_variety_focused
	),
	Balanced(
		1.0, Res.string.label_balanced, Res.string.label_variety_balanced,
		Res.string.info_variety_balanced
	),
	Adventurous(
		1.6, Res.string.label_adventurous, Res.string.label_variety_adventurous,
		Res.string.info_variety_adventurous
	);

	companion object {
		fun of(temperature: Double) = when {
			temperature < 0.4 -> Focused
			temperature < 1.2 -> Balanced
			else -> Adventurous
		}
	}
}

private const val SONGS_STEP = 5

/**
 * Name, songs, variety and pause of an AudioMuse-AI radio, whose playlist is [playlist]; there
 * is no recipe to edit, AudioMuse-AI keeps only its blend. [onDelete], when given, adds Delete
 * radio, confirmed first, to the playlist's owner.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditRadioSheet(
	playlist: DomainPlaylist,
	radio: AudioMuseRadio,
	onDismissRequest: () -> Unit,
	onSaved: () -> Unit = {},
	onDelete: (() -> Unit)? = null
) {
	val repository = koinInject<AudioMuseRepository>()
	val audioMuse = koinInject<AudioMuseManager>()
	val sessionManager = koinInject<SessionManager>()
	val snackBarManager = koinInject<SnackBarManager>()
	val scope = rememberCoroutineScope()
	val name = rememberTextFieldState(radio.name)
	var songs by rememberSaveable { mutableIntStateOf(radio.songs) }
	var variety by rememberSaveable { mutableStateOf(Variety.of(radio.temperature)) }
	var paused by rememberSaveable { mutableStateOf(!radio.enabled) }
	var saving by remember { mutableStateOf(false) }
	var error by remember { mutableStateOf<Exception?>(null) }
	val names = rememberRadioNameCheck()
	val newName = name.text.toString().trim()
	val clash = names.clash(newName)?.takeIf { newName != radio.name }
	var confirmingDelete by rememberSaveable { mutableStateOf(false) }
	val maxSongs = audioMuse.info.value?.alchemyMaxSongs ?: 200
	// the music server lets only the playlist's owner rename or delete it; AudioMuse-AI makes
	// radio playlists as its own user, which may not be this one
	val owner = playlist.owner == sessionManager.username
	val delete = onDelete?.takeIf { owner }

	if (confirmingDelete && delete != null) {
		DeleteRadioDialog(
			name = radio.name,
			onConfirm = {
				onDismissRequest()
				delete()
			},
			onDismissRequest = { confirmingDelete = false }
		)
		return
	}

	ModalBottomSheet(
		onDismissRequest = onDismissRequest,
		sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
	) {
		Column(
			modifier = Modifier.padding(horizontal = 16.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp)
		) {
			Text(
				stringResource(Res.string.title_edit_radio),
				style = MaterialTheme.typography.titleLarge
			)
			RadioNameField(name, clash, enabled = owner)
			if (!owner) Text(
				stringResource(Res.string.info_radio_rename_owner, playlist.owner.orEmpty()),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
			Row(verticalAlignment = Alignment.CenterVertically) {
				Column(Modifier.weight(1f)) {
					Text(
						stringResource(Res.string.label_songs_count),
						style = MaterialTheme.typography.bodyLarge
					)
					Text(
						stringResource(Res.string.info_songs_per_refresh),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
				OutlinedIconButton(
					onClick = { songs = (songs - SONGS_STEP).coerceAtLeast(SONGS_STEP) },
					enabled = songs > SONGS_STEP
				) { Icon(Icons.Outlined.Remove, stringResource(Res.string.action_fewer_songs)) }
				Text(
					"$songs",
					modifier = Modifier.widthIn(min = 48.dp),
					style = MaterialTheme.typography.titleMedium,
					textAlign = TextAlign.Center
				)
				OutlinedIconButton(
					onClick = { songs = (songs + SONGS_STEP).coerceAtMost(maxSongs) },
					enabled = songs < maxSongs
				) { Icon(Icons.Outlined.Add, stringResource(Res.string.action_more_songs)) }
			}
			Text(
				stringResource(Res.string.label_variety),
				style = MaterialTheme.typography.bodyLarge
			)
			SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
				Variety.entries.forEachIndexed { i, it ->
					SegmentedButton(
						selected = variety == it,
						onClick = { variety = it },
						shape = SegmentedButtonDefaults.itemShape(i, Variety.entries.size)
					) { Text(stringResource(it.label), maxLines = 1) }
				}
			}
			Text(
				stringResource(variety.info),
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
			ListItem(
				onClick = { paused = !paused },
				content = { Text(stringResource(Res.string.label_paused)) },
				supportingContent = { Text(stringResource(Res.string.info_radio_paused_switch)) },
				trailingContent = { Switch(checked = paused, onCheckedChange = null) }
			)
			error?.let {
				Text(
					(it as? RadioException)?.let { e -> stringResource(e.reason, e.name) }
						?: it.message.orEmpty(),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.error
				)
			}
			Row(
				modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
			) {
				if (delete != null) {
					TextButton(
						onClick = { confirmingDelete = true },
						colors = ButtonDefaults.textButtonColors(
							contentColor = MaterialTheme.colorScheme.error
						)
					) { Text(stringResource(Res.string.action_delete_radio)) }
					Spacer(Modifier.weight(1f))
				}
				TextButton(onClick = onDismissRequest) {
					Text(stringResource(Res.string.action_cancel))
				}
				Button(
					onClick = {
						// the radio's own temperature stays unless another variety was picked
						val temperature = if (variety == Variety.of(radio.temperature)) {
							radio.temperature
						} else variety.temperature
						scope.launch {
							saving = true
							error = null
							try {
								repository.editRadio(
									radio,
									radio.copy(
										name = newName,
										songs = songs,
										temperature = temperature,
										enabled = !paused
									),
									playlist.id
								)
								snackBarManager.notify(Res.string.notice_radio_saved, newName)
								onSaved()
								onDismissRequest()
							} catch (e: RadioNameTakenException) {
								names.refuse(e)
							} catch (e: Exception) {
								error = e
							} finally {
								saving = false
							}
						}
					},
					enabled = !saving && newName.isNotEmpty() && clash == null
				) { Text(stringResource(Res.string.action_save)) }
			}
		}
	}
}

@Composable
fun DeleteRadioDialog(name: String, onConfirm: () -> Unit, onDismissRequest: () -> Unit) {
	FormDialog(
		onDismissRequest = onDismissRequest,
		icon = { Icon(Icons.Outlined.Delete, null) },
		title = { Text(stringResource(Res.string.title_delete_radio)) },
		buttons = {
			DialogButton(onClick = onDismissRequest) {
				Text(stringResource(Res.string.action_cancel))
			}
			DialogButton(onClick = onConfirm, destructive = true) {
				Text(stringResource(Res.string.action_delete))
			}
		},
		content = {
			Text(stringResource(Res.string.info_delete_radio, name), textAlign = TextAlign.Center)
		}
	)
}

/** The names a radio can't take, read once; a name a save was refused for joins them. */
class RadioNameCheck {
	internal var names by mutableStateOf<RadioNames?>(null)
	private val refused = mutableStateMapOf<String, StringResource>()

	/** Why [name] is taken, or null while it's free (or not known yet). */
	fun clash(name: String) = refused[name] ?: names?.clash(name)

	fun refuse(e: RadioNameTakenException) {
		refused[e.name] = e.reason
	}
}

@Composable
fun rememberRadioNameCheck(): RadioNameCheck {
	val repository = koinInject<AudioMuseRepository>()
	val check = remember { RadioNameCheck() }
	// unknown, the save checks again
	LaunchedEffect(Unit) { check.names = runCatching { repository.radioNames() }.getOrNull() }
	return check
}

/** A radio's name, saying why [clash] keeps it from being saved. */
@Composable
fun RadioNameField(state: TextFieldState, clash: StringResource?, enabled: Boolean = true) {
	TextField(
		state = state,
		modifier = Modifier.fillMaxWidth(),
		label = { Text(stringResource(Res.string.label_name)) },
		lineLimits = TextFieldLineLimits.SingleLine,
		enabled = enabled,
		isError = clash != null,
		trailingIcon = clash?.let { { Icon(Icons.Outlined.Error, null) } },
		supportingText = clash?.let { { Text(stringResource(it, state.text.toString().trim())) } }
	)
}

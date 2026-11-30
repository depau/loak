package eu.depau.loak.domain.models.snackbars

import androidx.navigation3.runtime.NavKey
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource

data class PlayerEvent(
	/** The message; null with a [plural] one instead. */
	val resource: StringResource?,
	val args: List<Any> = emptyList(),
	val action: StringResource? = null,
	val onAction: (() -> Unit)? = null,
	/** Runs when the snackbar goes away without its action, for any reason. */
	val onDismiss: (() -> Unit)? = null,
	val dismissible: Boolean = false,
	/** Stays up (with a dismiss X when [dismissible]) until acted on or replaced. */
	val persistent: Boolean = false,
	/** The message by count, the first of [args]. */
	val plural: PluralStringResource? = null,
	/** Where the [action] goes, out of the player if it's open. */
	val opens: NavKey? = null
)

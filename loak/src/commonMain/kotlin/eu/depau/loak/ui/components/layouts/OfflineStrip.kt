package eu.depau.loak.ui.components.layouts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.depau.loak.domain.manager.ConnectivityManager
import eu.depau.loak.domain.manager.OfflineReason
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.models.settings.OfflineMode
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_go_online
import eu.depau.loak.generated.resources.action_retry
import eu.depau.loak.generated.resources.info_back_online
import eu.depau.loak.generated.resources.info_offline_forced
import eu.depau.loak.generated.resources.info_offline_no_network
import eu.depau.loak.generated.resources.info_offline_not_on_wifi
import eu.depau.loak.generated.resources.info_offline_server_unreachable
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Check
import eu.depau.loak.icons.outlined.Offline
import eu.depau.loak.icons.outlined.ServerOff
import eu.depau.loak.icons.outlined.WifiOff
import eu.depau.loak.ui.theme.ContinuousRoundedRectangle
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import kotlin.time.Duration.Companion.seconds

/** What the [OfflineStrip] says. */
enum class OfflineStripState(
	val icon: ImageVector,
	val text: StringResource,
	val action: StringResource? = null
) {
	NoNetwork(Icons.Outlined.WifiOff, Res.string.info_offline_no_network),
	Forced(Icons.Outlined.Offline, Res.string.info_offline_forced, Res.string.action_go_online),
	NotOnWiFi(Icons.Outlined.Offline, Res.string.info_offline_not_on_wifi),
	ServerUnreachable(
		Icons.Outlined.ServerOff,
		Res.string.info_offline_server_unreachable,
		Res.string.action_retry
	),
	BackOnline(Icons.Outlined.Check, Res.string.info_back_online)
}

/** Why the app is offline, or for a moment after it was, that it's back; null: say nothing. */
@Composable
fun offlineStripState(): OfflineStripState? {
	val reason by koinInject<ConnectivityManager>().offlineReason.collectAsStateWithLifecycle()
	var wasOffline by remember { mutableStateOf(reason != null) }
	var backOnline by remember { mutableStateOf(false) }
	LaunchedEffect(reason == null) {
		if (reason != null) {
			wasOffline = true
			backOnline = false
		} else if (wasOffline) {
			wasOffline = false
			backOnline = true
			delay(2.seconds)
			backOnline = false
		}
	}
	return when (reason) {
		OfflineReason.NoNetwork -> OfflineStripState.NoNetwork
		OfflineReason.Forced -> OfflineStripState.Forced
		OfflineReason.NotOnWiFi -> OfflineStripState.NotOnWiFi
		OfflineReason.ServerUnreachable -> OfflineStripState.ServerUnreachable
		null -> if (backOnline) OfflineStripState.BackOnline else null
	}
}

private val BackOnlineGreen = Color(0xFF2E7D4F)

/**
 * The app's only offline indicator: a thin strip in the bottom stack, under the mini player,
 * saying why only downloads play and offering what helps (going online, retrying now; the app
 * retries by itself too, never saying when). [floating]: inset with rounded corners, like the
 * detached mini player; otherwise edge to edge. [bottomInset]: room kept below it, for the
 * system bar.
 */
@Composable
fun OfflineStrip(
	state: OfflineStripState?,
	modifier: Modifier = Modifier,
	floating: Boolean = true,
	bottomInset: Dp = 0.dp
) {
	// what it said last, while it goes away
	var shown by remember { mutableStateOf(state) }
	if (state != null) shown = state
	val connectivity = koinInject<ConnectivityManager>()
	val preferenceManager = koinInject<PreferenceManager>()

	AnimatedVisibility(
		visible = state != null,
		modifier = modifier,
		enter = expandVertically() + fadeIn(),
		exit = shrinkVertically() + fadeOut()
	) {
		val strip = shown ?: return@AnimatedVisibility
		val back = strip == OfflineStripState.BackOnline
		val action: (() -> Unit)? = when (strip) {
			OfflineStripState.Forced -> { { preferenceManager.offlineMode = OfflineMode.Auto } }
			OfflineStripState.ServerUnreachable -> connectivity::retry
			else -> null
		}
		val actionLabel = strip.action?.let { stringResource(it) }
		Surface(
			modifier = Modifier
				.padding(
					start = if (floating) 12.dp else 0.dp,
					end = if (floating) 12.dp else 0.dp,
					bottom = (if (floating) 12.dp else 0.dp) + bottomInset
				)
				.fillMaxWidth()
				.height(28.dp),
			shape = if (floating) ContinuousRoundedRectangle(8.dp, 8.dp, 16.dp, 16.dp)
			else RectangleShape,
			color = if (back) BackOnlineGreen else MaterialTheme.colorScheme.inverseSurface,
			contentColor = if (back) Color.White else MaterialTheme.colorScheme.inverseOnSurface
		) {
			Row(
				modifier = if (action != null) {
					Modifier.clickable(onClickLabel = actionLabel, onClick = action)
				} else Modifier,
				horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
				verticalAlignment = Alignment.CenterVertically
			) {
				Icon(strip.icon, contentDescription = null, modifier = Modifier.size(14.dp))
				Text(
					stringResource(strip.text),
					modifier = Modifier.weight(1f, fill = false),
					style = MaterialTheme.typography.labelMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				if (actionLabel != null) Text(
					actionLabel,
					style = MaterialTheme.typography.labelMedium,
					fontWeight = FontWeight.SemiBold,
					textDecoration = TextDecoration.Underline,
					maxLines = 1
				)
			}
		}
	}
}

package eu.depau.loak.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_go_to_downloads
import eu.depau.loak.generated.resources.title_youre_offline
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Download
import eu.depau.loak.icons.outlined.Offline
import eu.depau.loak.ui.navigation.Screen
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** In place of what needs the server, offline: why it's not there, and the way to what plays. */
@Composable
fun YoureOffline(message: StringResource, modifier: Modifier = Modifier) {
	val backStack = LocalNavStack.current
	Column(
		modifier.padding(24.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
	) {
		Box(
			Modifier.size(72.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
			contentAlignment = Alignment.Center
		) {
			Icon(
				Icons.Outlined.Offline,
				null,
				Modifier.size(36.dp),
				tint = MaterialTheme.colorScheme.onSecondaryContainer
			)
		}
		Text(
			stringResource(Res.string.title_youre_offline),
			Modifier.padding(top = 8.dp),
			style = MaterialTheme.typography.titleLarge
		)
		Text(
			stringResource(message),
			Modifier.widthIn(max = 320.dp),
			style = MaterialTheme.typography.bodyMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			textAlign = TextAlign.Center
		)
		FilledTonalButton(
			onClick = dropUnlessResumed { backStack.add(Screen.Downloads()) },
			modifier = Modifier.padding(top = 8.dp)
		) {
			Icon(Icons.Outlined.Download, null, Modifier.size(ButtonDefaults.IconSize))
			Text(
				stringResource(Res.string.action_go_to_downloads),
				Modifier.padding(start = ButtonDefaults.IconSpacing)
			)
		}
	}
}

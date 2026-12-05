package eu.depau.loak.ui.screens.backup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** How loud a [BackupBanner] is: a plain fact, or something that fails or gets replaced. */
internal enum class BackupBannerTone { Neutral, Error }

/**
 * A message inside a backup page, never a dialog: the page stays usable while it shows, so
 * whatever went wrong can be undone from the same screen.
 */
@Composable
internal fun BackupBanner(
	text: String,
	modifier: Modifier = Modifier,
	tone: BackupBannerTone = BackupBannerTone.Neutral,
	icon: ImageVector? = null,
	title: String? = null
) {
	val error = tone == BackupBannerTone.Error
	val strong = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
	val body = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
	Surface(
		modifier = modifier,
		shape = MaterialTheme.shapes.largeIncreased,
		color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
		contentColor = strong,
		border = if (error) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
	) {
		Row(
			modifier = Modifier.padding(16.dp),
			horizontalArrangement = Arrangement.spacedBy(16.dp),
			verticalAlignment = Alignment.Top
		) {
			icon?.let { Icon(it, null) }
			Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
				title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
				Text(text, style = MaterialTheme.typography.bodyMedium, color = body)
			}
		}
	}
}

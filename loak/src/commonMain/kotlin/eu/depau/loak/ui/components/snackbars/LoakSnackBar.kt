package eu.depau.loak.ui.components.snackbars

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
fun LoakSnackBar(
	snackBarData: SnackbarData,
	modifier: Modifier = Modifier
) {
	Snackbar(
		// the keyboard covers the nav bar, so sit above whichever is taller
		modifier = modifier.windowInsetsPadding(
			WindowInsets.navigationBars.union(WindowInsets.ime)
		),
		snackbarData = snackBarData,
		shape = MaterialTheme.shapes.large,
		containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
		contentColor = MaterialTheme.colorScheme.onSurface,
		actionColor = MaterialTheme.colorScheme.primary,
		actionContentColor = MaterialTheme.colorScheme.primary,
		dismissActionContentColor = MaterialTheme.colorScheme.onSurfaceVariant
	)
}

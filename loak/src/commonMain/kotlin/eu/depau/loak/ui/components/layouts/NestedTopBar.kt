package eu.depau.loak.ui.components.layouts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_more
import eu.depau.loak.generated.resources.action_navigate_back
import eu.depau.loak.generated.resources.action_refresh
import eu.depau.loak.ui.components.common.TooltipBox
import org.jetbrains.compose.resources.stringResource
import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.ArrowBack
import eu.depau.loak.icons.outlined.MoreVert
import eu.depau.loak.ui.components.sheets.FeedbackMenuItem
import eu.depau.loak.ui.components.sheets.sendFeedbackAction
import eu.depau.loak.ui.util.escapeToDismiss
import androidx.compose.foundation.layout.add
import eu.depau.loak.ui.util.windowControlsInsets
import eu.depau.loak.ui.screens.queue.QueuePaneToggle
import eu.depau.loak.ui.screens.search.SearchCategory
import eu.depau.loak.ui.util.windowDragArea


object NestedTopBarDefaults {
	@Composable
	fun NavigationAction(
		colors: NestedTopBarButtonColors = NestedTopBarButtonDefaults.colors()
	) {
		val backStack = LocalNavStack.current
		TopBarButton(
			modifier = Modifier.padding(start = 20.dp, end = 13.dp),
			onClick = dropUnlessResumed {
				if (backStack.size > 1) {
					backStack.removeLastOrNull()
				}
			},
			colors = colors
		) {
			Icon(
				imageVector = Icons.Outlined.ArrowBack,
				contentDescription = stringResource(Res.string.action_navigate_back)
			)
		}
	}
}

@Composable
fun NestedTopBar(
	title: @Composable () -> Unit,
	actions: @Composable RowScope.() -> Unit = {},
	navigationAction: @Composable () -> Unit = NestedTopBarDefaults::NavigationAction,
	colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
	/** False for a pane with another pane to its right (list-detail), which owns the bar's end. */
	trailing: Boolean = true,
	/** When non-null, a search button opening the search page with this chip preselected. */
	searchCategory: SearchCategory? = null,
	/** False where the screen's own top-right ⋮ holds Send feedback instead. */
	feedbackMenu: Boolean = true,
) {
	TopAppBar(
		modifier = Modifier.windowDragArea(),
		title = title,
		colors = colors,
		actions = {
			Row(
				modifier = Modifier.padding(end = 20.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalAlignment = Alignment.CenterVertically
			) {
				actions()
				refreshButtonSlot()?.let { slot ->
					TooltipBox("${stringResource(Res.string.action_refresh)} (F5)") {
						TopBarButton(onClick = { slot.refresh?.invoke() }) { RefreshIcon(slot) }
					}
				}
				if (searchCategory != null) SearchTopBarAction(searchCategory)
				if (trailing && feedbackMenu && sendFeedbackAction() != null) {
					TopBarMenu({ TopBarButton(onClick = it) { Icon(Icons.Outlined.MoreVert, stringResource(Res.string.action_more)) } }) {
						FeedbackMenuItem(it)
					}
				}
				if (trailing) QueuePaneToggle()
			}
		},
		navigationIcon = navigationAction,
		// a list pane with a detail pane to its right only meets the window's left edge
		windowInsets = TopAppBarDefaults.windowInsets.add(windowControlsInsets(right = trailing)),
	)
}

data class NestedTopBarButtonColors(
	val containerColor: Color,
	val contentColor: Color,
	val disabledContainerColor: Color,
	val disabledContentColor: Color
)

object NestedTopBarButtonDefaults {
	@Composable
	fun colors(
		containerColor: Color = Color.Unspecified,
		contentColor: Color = Color.Unspecified,
		disabledContainerColor: Color = Color.Unspecified,
		disabledContentColor: Color = Color.Unspecified
	) = NestedTopBarButtonColors(
		containerColor = containerColor.takeOrElse { MaterialTheme.colorScheme.surfaceContainer },
		contentColor = contentColor.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
		disabledContainerColor = disabledContainerColor.takeOrElse { MaterialTheme.colorScheme.surfaceContainerLow },
		disabledContentColor = disabledContentColor
			.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .5f) }
	)
}

@Composable
fun TopBarButton(
	modifier: Modifier = Modifier,
	onClick: () -> Unit,
	enabled: Boolean = true,
	colors: NestedTopBarButtonColors = NestedTopBarButtonDefaults.colors(),
	shape: Shape = CircleShape,
	shadowElevation: Dp = 0.dp,
	content: @Composable BoxScope.() -> Unit
) {
	Surface(
		modifier = modifier.size(40.dp),
		onClick = onClick,
		enabled = enabled,
		shape = shape,
		shadowElevation = shadowElevation,
		color = if (enabled) colors.containerColor else colors.disabledContainerColor,
		contentColor = if (enabled) colors.contentColor else colors.disabledContentColor
	) {
		Box(contentAlignment = Alignment.Center) {
			Box(
				modifier = Modifier.size(24.dp),
				content = content
			)
		}
	}
}

/** A top bar's ⋮ [button] and the menu it opens; [items] get the function that closes it. */
@Composable
fun TopBarMenu(
	button: @Composable (open: () -> Unit) -> Unit,
	items: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
	Box {
		var expanded by remember { mutableStateOf(false) }
		TooltipBox(stringResource(Res.string.action_more)) { button { expanded = true } }
		DropdownMenu(
			expanded = expanded,
			onDismissRequest = { expanded = false },
			modifier = Modifier.escapeToDismiss { expanded = false }
		) { items { expanded = false } }
	}
}

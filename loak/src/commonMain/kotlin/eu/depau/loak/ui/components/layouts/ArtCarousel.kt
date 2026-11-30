package eu.depau.loak.ui.components.layouts

import eu.depau.loak.ui.components.common.LocalAvailability
import eu.depau.loak.ui.components.common.unavailable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.CarouselDefaults
import androidx.compose.material3.carousel.CarouselItemScope
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.NavKey
import kotlinx.collections.immutable.ImmutableList
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_see_all
import org.jetbrains.compose.resources.stringResource
import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.ui.components.common.CoverArt

@Composable
fun <T> ArtCarousel(
	title: String,
	items: ImmutableList<T>,
	destination: NavKey? = null,
	content: @Composable CarouselItemScope.(item: T) -> Unit
) {
	val backStack = LocalNavStack.current

	if (items.isNotEmpty()) {
		val state = rememberCarouselState { items.count() }
		Column(Modifier.padding(horizontal = 16.dp)) {
			if (destination != null) {
				Row(
					modifier = Modifier
						.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween
				) {
					Text(
						title,
						style = MaterialTheme.typography.titleMediumEmphasized,
						fontWeight = FontWeight(600),
						modifier = Modifier.heightIn(min = 32.dp).padding(top = 8.dp)
					)
					Text(
						stringResource(Res.string.action_see_all),
						style = MaterialTheme.typography.labelLarge,
						color = MaterialTheme.colorScheme.primary,
						modifier = Modifier
							.heightIn(min = 32.dp).padding(top = 8.dp)
							.clickable(onClick = dropUnlessResumed {
								backStack.add(destination)
							})
					)
				}
			} else {
				Text(
					title,
					style = MaterialTheme.typography.titleMediumEmphasized,
					fontWeight = FontWeight(600),
					modifier = Modifier.heightIn(min = 32.dp).padding(top = 8.dp)
				)
			}
			HorizontalMultiBrowseCarousel(
				state = state,
				flingBehavior = CarouselDefaults.multiBrowseFlingBehavior(
					state = state
				),
				modifier = Modifier
					.fillMaxWidth()
					.wrapContentHeight()
					.padding(top = 16.dp, bottom = 16.dp),
				preferredItemWidth = 150.dp,
				itemSpacing = 8.dp
			) { index ->
				content(items[index])
			}
		}
	}
}

@Composable
fun CarouselItemScope.ArtCarouselItem(
	coverArtId: String?,
	title: String,
	subtitle: String? = null,
	contentDescription: String?,
	onSelect: (() -> Unit)? = null,
	/** Null for a card that opens nothing, like an item the library does not have. */
	onClick: (() -> Unit)? = {},
	/** The album, artist or playlist's, to dim it when there's nothing to play offline. */
	id: String? = null
) {
	val focusManager = LocalFocusManager.current

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.unavailable(id != null && !LocalAvailability.current.collection(id))
	) {
		CoverArt(
			coverArtId = coverArtId,
			contentDescription = contentDescription,
			modifier = Modifier
				.fillMaxWidth()
				.maskClip(MaterialTheme.shapes.large),
			shape = RectangleShape,
			onClick = onClick?.let { click ->
				{
					focusManager.clearFocus(true)
					click()
				}
			},
			onLongClick = onSelect
		)

		Text(
			text = title,
			style = MaterialTheme.typography.bodyMedium,
			fontWeight = FontWeight.Medium,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier
				.padding(top = 8.dp, start = 4.dp, end = 4.dp)
		)

		subtitle?.let {
			Text(
				text = subtitle,
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier
					.fillMaxWidth()
					.padding(start = 4.dp, end = 4.dp),
				maxLines = 2
			)
		}
	}
}

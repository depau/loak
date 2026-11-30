package eu.depau.loak.ui.components.common

import eu.depau.loak.di.CoverArtId
import eu.depau.loak.icons.outlined.Note
import androidx.compose.foundation.layout.fillMaxSize
import eu.depau.loak.ui.util.onSecondaryClick
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.SubcomposeAsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.info_image_failed_to_load
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Error
import eu.depau.loak.ui.theme.defaultFont
import eu.depau.loak.util.Logger
import coil3.compose.LocalPlatformContext as LocalCoilPlatformContext
import eu.depau.loak.ui.theme.CoverArtShape

@Composable
fun CoverArt(
	modifier: Modifier = Modifier,
	coverArtId: String?,
	contentScale: ContentScale = if (coverArtId?.startsWith("ar-") == true) ContentScale.Crop else ContentScale.Fit,
	contentDescription: String? = null,
	onClick: (() -> Unit)? = null,
	onLongClick: (() -> Unit)? = null,
	square: Boolean = true,
	crossfadeMs: Int = 500,
	shadowElevation: Dp = 0.dp,
	interactionSource: MutableInteractionSource? = null,
	shape: Shape? = null,
	placeholderIcon: ImageVector = Icons.Outlined.Note
) {
	val coilPlatformContext = LocalCoilPlatformContext.current

	val imageLoader = koinInject<ImageLoader>()
	val preferenceManager = koinInject<PreferenceManager>()

	val shape = shape ?: CoverArtShape

	val model = remember(coverArtId, preferenceManager.customHeaders) {
		// an image URL (art from outside the library, like Koito's) loads as it is, without the
		// headers meant for the music server
		val url = coverArtId?.takeIf { "://" in it }
		val networkHeaders = NetworkHeaders.Builder().apply {
			if (url == null) preferenceManager.customHeadersMap().forEach { (k, v) -> add(k, v) }
		}.build()
		ImageRequest.Builder(coilPlatformContext)
			.data(url ?: coverArtId?.let { CoverArtId(it) })
			.diskCachePolicy(CachePolicy.ENABLED)
			.memoryCachePolicy(CachePolicy.ENABLED)
			.crossfade(crossfadeMs)
			.httpHeaders(networkHeaders)
			.build()
	}

	val commonModifier = modifier
		.then(if (square) Modifier.aspectRatio(1f) else Modifier)
		.shadow(shadowElevation, shape)
		.clip(shape)
		.background(MaterialTheme.colorScheme.surfaceContainer)
		.then(
			if (onClick != null)
				Modifier.onSecondaryClick(onLongClick).combinedClickable(
					onClick = onClick,
					onLongClick = onLongClick,
					interactionSource = interactionSource
				)
			else if (onLongClick != null)
				Modifier.onSecondaryClick(onLongClick).combinedClickable(
					onClick = {},
					onLongClick = onLongClick,
					interactionSource = interactionSource
				)
			else Modifier
		)
		.then(
			if (interactionSource != null)
				Modifier.indication(interactionSource, ripple())
			else Modifier
		)

	// Missing art stays distinct from the container behind it.
	if (coverArtId.isNullOrBlank()) return Box(
		commonModifier.background(MaterialTheme.colorScheme.surfaceContainerHighest),
		contentAlignment = Alignment.Center
	) {
		Icon(
			placeholderIcon,
			null,
			Modifier.fillMaxSize(0.4f),
			tint = MaterialTheme.colorScheme.onSurfaceVariant
		)
	}
	SubcomposeAsyncImage(
		model = model,
		imageLoader = imageLoader,
		contentDescription = contentDescription,
		modifier = commonModifier,
		contentScale = contentScale,
		error = {
			LaunchedEffect(it.result.throwable) {
				Logger.w(
					"CoverArt",
					"Failed to load cover art, falling back to placeholder",
					it.result.throwable
				)
			}
			LazyColumn(
				horizontalAlignment = Alignment.CenterHorizontally,
				verticalArrangement = Arrangement.Center
			) {
				item { Icon(Icons.Outlined.Error, null) }
				item {
					Text(
						stringResource(Res.string.info_image_failed_to_load),
						maxLines = 1,
						autoSize = TextAutoSize.StepBased(
							minFontSize = 1.sp,
							maxFontSize = 14.sp
						),
						fontFamily = defaultFont(grade = 10, round = 100f),
						modifier = Modifier.semantics { hideFromAccessibility() }
					)
				}
			}
		}
	)
}

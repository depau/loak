package eu.depau.loak.ui.util

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.launch
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.info_explicit
import eu.depau.loak.generated.resources.info_external_song
import eu.depau.loak.generated.resources.info_external_song_description
import org.jetbrains.compose.resources.stringResource
import eu.depau.loak.di.LocalSnackBarState
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.domain.models.DomainSongArtist
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.filled.Explicit
import eu.depau.loak.ui.theme.warning

val InlineExplicitIcon = persistentMapOf(
	"InlineExplicitIcon" to InlineTextContent(
		Placeholder(
			width = 16.sp,
			height = 16.sp,
			placeholderVerticalAlign = PlaceholderVerticalAlign.Center
		)
	) {
		Icon(
			imageVector = Icons.Filled.Explicit,
			contentDescription = stringResource(Res.string.info_explicit)
		)
	}
)

val InlineExplicitIconLarge = persistentMapOf(
	"InlineExplicitIcon" to InlineTextContent(
		Placeholder(
			width = 20.sp,
			height = 20.sp,
			placeholderVerticalAlign = PlaceholderVerticalAlign.Center
		)
	) {
		Icon(
			imageVector = Icons.Filled.Explicit,
			contentDescription = stringResource(Res.string.info_explicit)
		)
	}
)

fun AnnotatedString.Builder.appendBulletPoint()
	= append(" • ")

/** [artists], each a link calling [onClick] with its id; plain names without [onClick]. */
fun AnnotatedString.Builder.appendArtists(
	artists: List<DomainSongArtist>,
	onClick: ((artistId: String) -> Unit)?,
	linkStyles: TextLinkStyles = TextLinkStyles()
) {
	val listener = onClick?.let {
		LinkInteractionListener { annotation -> it((annotation as LinkAnnotation.Clickable).tag) }
	}
	artists.forEachIndexed { index, artist ->
		if (listener == null) append(artist.name)
		else withLink(
			link = LinkAnnotation.Clickable(
				linkInteractionListener = listener,
				tag = artist.id,
				styles = linkStyles
			)
		) {
			append(artist.name)
		}
		if (index != artists.lastIndex) {
			append(", ")
		}
	}
}

/**
 * "Album • year • artists". Links only with [onClickArtist] (the artists, the External
 * marker's explanation) and [onClickAlbum]: a row that acts on a tap gets plain text, since a
 * link in it would take the taps meant for the row.
 */
@Composable
fun buildSongInfoString(
	song: DomainSong,
	onClickArtist: ((artistId: String) -> Unit)? = null,
	showExternal: Boolean = true,
	showAlbum: Boolean = true,
	showYear: Boolean = true,
	/** Makes the album a link too. */
	onClickAlbum: (() -> Unit)? = null,
	linkStyles: TextLinkStyles = TextLinkStyles()
): AnnotatedString {
	val snackBarState = LocalSnackBarState.current
	val extSnackBarText = stringResource(Res.string.info_external_song_description)
	val scope = rememberCoroutineScope()

	return buildAnnotatedString {
		if ((song.isExternal || song.id.startsWith("ext-")) && showExternal) {
			val label = stringResource(Res.string.info_external_song)
			val style = SpanStyle(color = MaterialTheme.colorScheme.warning)
			if (onClickArtist == null) withStyle(style) { append(label) }
			else withLink(
				link = LinkAnnotation.Clickable(
					linkInteractionListener = LinkInteractionListener {
						scope.launch {
							snackBarState.currentSnackbarData?.dismiss()
							snackBarState.showSnackbar(extSnackBarText)
						}
					},
					tag = "external",
					styles = TextLinkStyles(style = style.copy(textDecoration = TextDecoration.Underline))
				)
			) {
				append(label)
			}
			appendBulletPoint()
		}

		if (showAlbum) {
			if (onClickAlbum != null) {
				withLink(
					LinkAnnotation.Clickable(
						tag = "album",
						styles = linkStyles,
						linkInteractionListener = { onClickAlbum() }
					)
				) { append("${song.albumTitle}") }
			} else {
				append("${song.albumTitle}")
			}
			appendBulletPoint()
		}

		if (showYear && song.year != null) {
			append("${song.year}")
			appendBulletPoint()
		}

		appendArtists(
			artists = song.artists,
			onClick = onClickArtist,
			linkStyles = linkStyles
		)
	}
}

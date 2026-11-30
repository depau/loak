package eu.depau.loak.ui.screens.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.depau.loak.di.LocalBottomBarScrollManager
import eu.depau.loak.domain.history.HistoryListen
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.info_history_day
import eu.depau.loak.generated.resources.info_history_day_year
import eu.depau.loak.generated.resources.info_history_empty
import eu.depau.loak.generated.resources.info_history_empty_detail
import eu.depau.loak.generated.resources.info_history_source_local
import eu.depau.loak.generated.resources.info_not_in_library
import eu.depau.loak.generated.resources.info_recap_from
import eu.depau.loak.generated.resources.info_recap_source_local
import eu.depau.loak.generated.resources.info_recap_source_unreadable
import eu.depau.loak.generated.resources.label_today
import eu.depau.loak.generated.resources.label_yesterday
import eu.depau.loak.generated.resources.month_1
import eu.depau.loak.generated.resources.month_10
import eu.depau.loak.generated.resources.month_11
import eu.depau.loak.generated.resources.month_12
import eu.depau.loak.generated.resources.month_2
import eu.depau.loak.generated.resources.month_3
import eu.depau.loak.generated.resources.month_4
import eu.depau.loak.generated.resources.month_5
import eu.depau.loak.generated.resources.month_6
import eu.depau.loak.generated.resources.month_7
import eu.depau.loak.generated.resources.month_8
import eu.depau.loak.generated.resources.month_9
import eu.depau.loak.generated.resources.title_listening_history
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.History
import eu.depau.loak.icons.outlined.Smartphone
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.ui.components.common.ContentUnavailable
import eu.depau.loak.ui.components.common.CoverArt
import eu.depau.loak.ui.components.common.MarqueeText
import eu.depau.loak.ui.components.common.SongRow
import eu.depau.loak.ui.components.common.unavailable
import eu.depau.loak.ui.components.layouts.NestedTopBar
import eu.depau.loak.ui.components.layouts.RootBottomBar
import eu.depau.loak.ui.screens.history.viewmodels.HistoryViewModel
import eu.depau.loak.ui.screens.settings.dayNames
import eu.depau.loak.ui.screens.settings.historySourceLabel
import eu.depau.loak.ui.theme.SmallCoverArtShape
import eu.depau.loak.ui.util.withoutTop
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Song by song, what was listened to, newest first and by day: the picked scrobbler's listens,
 * or this device's plays without one. A listen the library does not have is shown dimmed and
 * plays nothing; every other row is the app's song row.
 */
@Composable
fun HistoryScreen() {
	val viewModel = koinViewModel<HistoryViewModel>()
	val state by viewModel.state.collectAsStateWithLifecycle()
	val player = koinInject<MediaPlayerViewModel>()
	val zone = remember { TimeZone.currentSystemDefault() }
	val today = remember { Clock.System.now().toLocalDateTime(zone).date }
	val days = remember(state.listens) {
		state.listens.groupBy { Instant.fromEpochSeconds(it.at).toLocalDateTime(zone).date }
	}

	Scaffold(
		topBar = { NestedTopBar({ Text(stringResource(Res.string.title_listening_history)) }) },
		bottomBar = { RootBottomBar(scrolled = LocalBottomBarScrollManager.current.isTriggered) }
	) { innerPadding ->
		LazyColumn(
			Modifier.fillMaxSize().padding(top = innerPadding.calculateTopPadding()),
			contentPadding = innerPadding.withoutTop()
		) {
			item { SourceLine(viewModel.sourceId, state.unreadable) }
			days.forEach { (date, listens) ->
				item { DayHeader(date, today) }
				items(listens) { listen ->
					val time = Instant.fromEpochSeconds(listen.at).toLocalDateTime(zone)
						.let { "${it.hour.twoDigits()}:${it.minute.twoDigits()}" }
					val song = listen.song
					if (song != null) SongRow(
						song = song,
						onClick = { player.playNow(song) },
						modifier = Modifier.fillMaxWidth(),
						trailingText = time
					) else NotInLibraryRow(listen, time)
				}
			}
			if (state.next != null) item {
				// the end of the list is in sight: read on
				LaunchedEffect(state.next) { viewModel.more() }
				Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
					ContainedLoadingIndicator(Modifier.size(48.dp))
				}
			} else if (state.listens.isEmpty() && !state.unreadable) item {
				Column(
					Modifier.fillParentMaxSize().padding(horizontal = 32.dp),
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
				) {
					ContentUnavailable(
						Modifier,
						icon = Icons.Outlined.History,
						label = stringResource(Res.string.info_history_empty)
					)
					Text(
						stringResource(Res.string.info_history_empty_detail),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						textAlign = TextAlign.Center
					)
				}
			}
		}
	}
}

/** "From Koito" or "This device", and when the source could not be read, that it couldn't. */
@Composable
private fun SourceLine(sourceId: String?, unreadable: Boolean) {
	val name = sourceId?.let { stringResource(historySourceLabel(it)) }
	Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Icon(
				if (name == null) Icons.Outlined.Smartphone else Icons.Outlined.History,
				null,
				Modifier.size(16.dp),
				tint = MaterialTheme.colorScheme.onSurfaceVariant
			)
			Text(
				if (name == null) stringResource(Res.string.info_history_source_local)
				else stringResource(Res.string.info_recap_from, name),
				style = MaterialTheme.typography.labelLarge,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.padding(start = 8.dp)
			)
		}
		if (unreadable) Text(
			stringResource(
				Res.string.info_recap_source_unreadable,
				name ?: stringResource(Res.string.info_recap_source_local)
			),
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.error
		)
	}
}

/** Today, Yesterday, then "Mon 24 Nov" (with the year when it is not this one). */
@Composable
private fun DayHeader(date: LocalDate, today: LocalDate) {
	val label = when (date) {
		today -> stringResource(Res.string.label_today)
		today.minus(1, DateTimeUnit.DAY) -> stringResource(Res.string.label_yesterday)
		else -> {
			// the names count from Sunday, the week from Monday
			val weekday = stringResource(dayNames[(date.dayOfWeek.ordinal + 1) % 7])
			val month = stringResource(monthNames[date.month.ordinal])
			if (date.year == today.year) {
				stringResource(Res.string.info_history_day, weekday, date.day, month)
			} else {
				val year = date.year
				stringResource(Res.string.info_history_day_year, weekday, date.day, month, year)
			}
		}
	}
	Text(
		label,
		style = MaterialTheme.typography.titleSmall,
		color = MaterialTheme.colorScheme.primary,
		modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
	)
}

/** A listen the library has nothing for: shown the way the source tells it, and inert. */
@Composable
private fun NotInLibraryRow(listen: HistoryListen, time: String) {
	ListItem(
		modifier = Modifier.fillMaxWidth().unavailable(true),
		headlineContent = { Text(listen.title, maxLines = 2) },
		supportingContent = {
			MarqueeText(
				listOfNotNull(listen.artist, stringResource(Res.string.info_not_in_library))
					.joinToString(" · ")
			)
		},
		leadingContent = {
			CoverArt(
				coverArtId = listen.imageUrl,
				modifier = Modifier.size(50.dp),
				shape = SmallCoverArtShape
			)
		},
		trailingContent = {
			Text(
				time,
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}
	)
}

private fun Int.twoDigits() = toString().padStart(2, '0')

private val monthNames = listOf(
	Res.string.month_1, Res.string.month_2, Res.string.month_3, Res.string.month_4,
	Res.string.month_5, Res.string.month_6, Res.string.month_7, Res.string.month_8,
	Res.string.month_9, Res.string.month_10, Res.string.month_11, Res.string.month_12
)

package eu.depau.loak.ui.screens.history.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.depau.loak.domain.history.HistoryFeed
import eu.depau.loak.domain.history.HistoryListen
import eu.depau.loak.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

data class HistoryState(
	val listens: List<HistoryListen> = emptyList(),
	/** Epoch seconds the next page ends before; null once there is nothing more to read. */
	val next: Long? = Clock.System.now().epochSeconds + 1,
	/** The source could not be read: what is shown is all there is. */
	val unreadable: Boolean = false
)

/** The Listening history screen's listens, read a page at a time as the list scrolls. */
class HistoryViewModel(private val feed: HistoryFeed) : ViewModel() {
	/** Picked once: a source switched in settings shows the next time the screen opens. */
	private val source = feed.source()

	/** The remote source's id, or null for this device's play log. */
	val sourceId = source?.id

	private val _state = MutableStateFlow(HistoryState())
	val state: StateFlow<HistoryState> = _state.asStateFlow()

	private var job: Job? = null

	/** Reads the next page, unless one is on its way or there is none. */
	fun more() {
		val before = _state.value.next ?: return
		if (job?.isActive == true) return
		job = viewModelScope.launch {
			val page = try {
				feed.page(source, before)
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				Logger.w(TAG, "could not read the listening history", e)
				null
			}
			_state.update {
				if (page == null) it.copy(next = null, unreadable = true)
				else it.copy(listens = it.listens + page.listens, next = page.next)
			}
		}
	}

	private companion object {
		const val TAG = "HistoryViewModel"
	}
}

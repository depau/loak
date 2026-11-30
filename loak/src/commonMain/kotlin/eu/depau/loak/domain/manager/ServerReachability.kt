package eu.depau.loak.domain.manager

import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Whether the server answers, learnt from the app's own requests ([ktorPlugin]): one that gets
 * no answer (can't connect, times out, a proxy in front of the server answers 5xx) is
 * confirmed with a [ping]. While the server stays unreachable it's pinged again after growing
 * pauses ([backoff]), and at once on [retry] or when the network changes. Without a network
 * there's no verdict: being offline then has another reason.
 */
class ServerReachability(
	scope: CoroutineScope,
	private val network: StateFlow<NetworkStatus>,
	/** Asks the server for an answer; throws when there's none. */
	private val ping: suspend () -> Unit,
	private val backoff: List<Duration> = listOf(5.seconds, 10.seconds, 30.seconds, 60.seconds),
) {
	val reachable: StateFlow<Boolean>
		field = MutableStateFlow(true)

	private enum class Event { Answered, Failed, Retry }

	private val events = Channel<Event>(Channel.UNLIMITED)

	/** Install into the server's client: every request tells how it went. */
	val ktorPlugin = createClientPlugin("ServerReachability") {
		on(Send) { request ->
			try {
				proceed(request).also { report(it.response.status.value < 500) }
			} catch (e: CancellationException) {
				throw e
			} catch (e: ResponseException) {
				report(e.response.status.value < 500)
				throw e
			} catch (e: Throwable) {
				// anything else is confirmed by a ping, which costs little if it was something else
				report(false)
				throw e
			}
		}
	}

	init {
		scope.launch { watch() }
		// another network may reach it: home Wi-Fi for a server on the LAN
		scope.launch { network.drop(1).collect { retry() } }
	}

	/** A request got an answer ([answered]) or none. */
	fun report(answered: Boolean) {
		events.trySend(if (answered) Event.Answered else Event.Failed)
	}

	/** Pings again now if the server is unreachable: the user asked, or the app came back. */
	fun retry() {
		events.trySend(Event.Retry)
	}

	private suspend fun watch() {
		while (true) {
			// reachable until a request gets no answer while there's a network
			while (events.receive() != Event.Failed || !network.value.connected) Unit
			var attempt = 0
			while (!answers()) {
				reachable.value = false
				// our own failed pings report too: they mustn't cut the pause short
				withTimeoutOrNull(backoff[minOf(attempt++, backoff.lastIndex)]) {
					while (events.receive() == Event.Failed) Unit
				}
			}
			reachable.value = true
		}
	}

	/** Pings once there's a network; true when the server answers. */
	private suspend fun answers(): Boolean {
		network.first { it.connected }
		return try {
			ping()
			true
		} catch (e: CancellationException) {
			throw e
		} catch (_: Throwable) {
			// Throwable: on the web a request that can't connect may not be an Exception
			false
		}
	}
}

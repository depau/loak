package eu.depau.loak.domain.manager

import eu.depau.loak.domain.models.settings.OfflineMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.io.IOException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ServerReachabilityTest {
	private class Server {
		var up = true
		val pings = mutableListOf<Long>()
	}

	private fun TestScope.reachability(
		server: Server,
		network: MutableStateFlow<NetworkStatus> = MutableStateFlow(NetworkStatus())
	) = ServerReachability(backgroundScope, network, ping = {
		server.pings += currentTime
		if (!server.up) error("no answer")
	}).also { runCurrent() }

	@Test
	fun aFailureIsConfirmedByAPing() = runTest {
		val server = Server()
		val r = reachability(server)
		// the server answers the ping: one failed request was a fluke
		r.report(false)
		runCurrent()
		assertTrue(r.reachable.value)
		assertEquals(1, server.pings.size)

		server.up = false
		r.report(false)
		runCurrent()
		assertFalse(r.reachable.value)
		// another request getting an answer checks again at once
		r.report(true)
		runCurrent()
		assertEquals(3, server.pings.size)
	}

	@Test
	fun retriesWithBackoffUntilItAnswers() = runTest {
		val server = Server().apply { up = false }
		val r = reachability(server)
		r.report(false)
		advanceTimeBy(200_000)
		// at once, then 5, 10, 30 s and every minute after
		assertEquals(listOf(0L, 5_000, 15_000, 45_000, 105_000, 165_000), server.pings)
		assertFalse(r.reachable.value)

		server.up = true
		advanceTimeBy(30_000)
		assertTrue(r.reachable.value)
	}

	@Test
	fun ourOwnFailedPingsDontCutThePauseShort() = runTest {
		val server = Server().apply { up = false }
		val r = reachability(server)
		r.report(false)
		runCurrent()
		// what the client plugin says about the ping itself
		r.report(false)
		advanceTimeBy(4_000)
		assertEquals(1, server.pings.size)
	}

	@Test
	fun retryAnAnswerOrANetworkChangePingAtOnce() = runTest {
		val server = Server().apply { up = false }
		val network = MutableStateFlow(NetworkStatus())
		val r = reachability(server, network)
		r.report(false)
		runCurrent()
		r.retry()
		runCurrent()
		assertEquals(2, server.pings.size)
		r.report(true)
		runCurrent()
		assertEquals(3, server.pings.size)
		// home Wi-Fi reaches a server on the LAN
		server.up = true
		network.value = NetworkStatus(cellular = true)
		runCurrent()
		assertEquals(4, server.pings.size)
		assertTrue(r.reachable.value)
		// reachable: nothing to retry
		r.retry()
		runCurrent()
		assertEquals(4, server.pings.size)
	}

	@Test
	fun noVerdictWithoutANetwork() = runTest {
		val server = Server().apply { up = false }
		val network = MutableStateFlow(NetworkStatus(connected = false))
		val r = reachability(server, network)
		// requests fail because the network is down, not the server
		r.report(false)
		advanceTimeBy(100_000)
		assertTrue(r.reachable.value)
		assertTrue(server.pings.isEmpty())

		network.value = NetworkStatus()
		r.report(false)
		runCurrent()
		assertFalse(r.reachable.value)
		// no pings while the network is down; one as soon as it's back
		network.value = NetworkStatus(connected = false)
		advanceTimeBy(100_000)
		val pings = server.pings.size
		advanceTimeBy(100_000)
		assertEquals(pings, server.pings.size)
		server.up = true
		network.value = NetworkStatus()
		runCurrent()
		assertTrue(r.reachable.value)
	}

	@Test
	fun theClientPluginReportsWhatTheServerSaid() = runTest {
		val server = Server().apply { up = false }
		var status = HttpStatusCode.OK
		var refuse = false
		val r = reachability(server)
		val client = HttpClient(MockEngine {
			if (refuse) throw IOException("connection refused")
			respond("", status)
		}) { install(r.ktorPlugin) }
		suspend fun request() = runCatching { client.get("http://server/rest/ping") }

		// auth errors and other client errors are answers
		status = HttpStatusCode.Unauthorized
		request()
		runCurrent()
		assertTrue(server.pings.isEmpty())
		// a proxy whose server is down
		status = HttpStatusCode.BadGateway
		request()
		runCurrent()
		assertFalse(r.reachable.value)

		server.up = true
		advanceTimeBy(10_000)
		assertTrue(r.reachable.value)
		refuse = true
		server.up = false
		request()
		runCurrent()
		assertFalse(r.reachable.value)
	}

	@Test
	fun reasons() {
		val up = NetworkStatus()
		assertNull(offlineReason(up, OfflineMode.Auto, reachable = true))
		assertEquals(
			OfflineReason.ServerUnreachable,
			offlineReason(up, OfflineMode.Auto, reachable = false)
		)
		// what the user can do something about comes first
		assertEquals(
			OfflineReason.Forced,
			offlineReason(NetworkStatus(connected = false), OfflineMode.Forced, reachable = false)
		)
		assertEquals(
			OfflineReason.NoNetwork,
			offlineReason(NetworkStatus(connected = false), OfflineMode.NoWiFi, reachable = false)
		)
		assertEquals(
			OfflineReason.NotOnWiFi,
			offlineReason(NetworkStatus(cellular = true), OfflineMode.NoWiFi, reachable = false)
		)
		assertNull(offlineReason(up, OfflineMode.NoWiFi, reachable = true))
	}
}

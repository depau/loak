package eu.depau.loak.domain.manager

import androidx.compose.runtime.snapshotFlow
import eu.depau.loak.domain.models.settings.OfflineMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Why the app is offline. */
enum class OfflineReason {
	/** Offline mode is on (Settings). */
	Forced,
	NoNetwork,
	/** Offline mode is "when not on Wi-Fi", and the network is metered. */
	NotOnWiFi,
	/** The network is up, but the server doesn't answer. */
	ServerUnreachable
}

internal fun offlineReason(network: NetworkStatus, mode: OfflineMode, reachable: Boolean) = when {
	mode == OfflineMode.Forced -> OfflineReason.Forced
	!network.connected -> OfflineReason.NoNetwork
	mode == OfflineMode.NoWiFi && network.cellular -> OfflineReason.NotOnWiFi
	!reachable -> OfflineReason.ServerUnreachable
	else -> null
}

/**
 * Online or not, and why, for the whole app: whatever needs the server (sync, scrobbles,
 * downloads, streaming) waits for [isOnline], whether the network is down, offline mode is on
 * or the server doesn't answer.
 */
class ConnectivityManager(
	network: NetworkMonitor,
	preferenceManager: PreferenceManager,
	/** Asks the server for an answer, throwing when there's none; see [ServerReachability]. */
	ping: suspend () -> Unit = {}
) {
	private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
	// Eagerly: stream/download URL builders read `.value` without collecting, so a lazily
	// started flow would stay at its initial value forever.
	private val started = SharingStarted.Eagerly

	val reachability = ServerReachability(scope, network.status, ping)

	val isCellular: StateFlow<Boolean> = network.status.map { it.cellular }
		.distinctUntilChanged()
		.stateIn(scope, started, network.status.value.cellular)
	val isRoaming: StateFlow<Boolean> = network.status.map { it.roaming }
		.distinctUntilChanged()
		.stateIn(scope, started, network.status.value.roaming)
	/** True while a charger is connected; platform-specific (desktop/web: always true). */
	val isCharging: StateFlow<Boolean> = network.isCharging

	/** Null while online. */
	val offlineReason: StateFlow<OfflineReason?> = combine(
		network.status,
		snapshotFlow { preferenceManager.offlineMode },
		reachability.reachable,
		::offlineReason
	)
		.distinctUntilChanged()
		.stateIn(
			scope,
			started,
			offlineReason(network.status.value, preferenceManager.offlineMode, reachable = true)
		)

	val isOnline: StateFlow<Boolean> = offlineReason.map { it == null }
		.distinctUntilChanged()
		.stateIn(scope, started, offlineReason.value == null)

	/** Checks again now whether the server answers, if it didn't. */
	fun retry() = reachability.retry()
}

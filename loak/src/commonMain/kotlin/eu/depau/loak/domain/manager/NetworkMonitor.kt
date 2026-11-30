package eu.depau.loak.domain.manager

import kotlinx.coroutines.flow.StateFlow

/** The device's default network, as the platform reports it. */
data class NetworkStatus(
	val connected: Boolean = true,
	/** "Pay for every byte": metered Wi-Fi hotspots count too. */
	val cellular: Boolean = false,
	val roaming: Boolean = false
)

/** The platform's view of the network and the charger; [ConnectivityManager] builds on it. */
expect class NetworkMonitor {
	val status: StateFlow<NetworkStatus>
	/** True while a charger is connected; platform-specific (desktop/web: always true). */
	val isCharging: StateFlow<Boolean>
}

package eu.depau.loak.domain.manager

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Desktop: the JVM reports no network state, so the network is always up and never cellular
 * (desktop is effectively Wi-Fi/Ethernet); whether the server answers is still known, see
 * [ServerReachability].
 */
actual class NetworkMonitor {
	actual val status: StateFlow<NetworkStatus> = MutableStateFlow(NetworkStatus())
	// a desktop has a charger by definition: never gates downloads
	actual val isCharging: StateFlow<Boolean> = MutableStateFlow(true)
}

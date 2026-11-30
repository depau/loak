package eu.depau.loak.domain.manager

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Web: the browser tab's network counts as always up (could be tied to `navigator.onLine`);
 * whether the server answers is still known, see [ServerReachability].
 */
actual class NetworkMonitor {
	actual val status: StateFlow<NetworkStatus> = MutableStateFlow(NetworkStatus())
	// a browser has no battery API we depend on: never gates downloads
	actual val isCharging: StateFlow<Boolean> = MutableStateFlow(true)
}

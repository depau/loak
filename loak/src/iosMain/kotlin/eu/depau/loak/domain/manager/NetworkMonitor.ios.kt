package eu.depau.loak.domain.manager

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_constrained
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIDevice
import platform.UIKit.UIDeviceBatteryState
import platform.UIKit.UIDeviceBatteryStateDidChangeNotification
import platform.darwin.dispatch_get_main_queue

/** True while the device is plugged in (charging or full). */
private fun chargingState(uid: UIDevice = UIDevice.currentDevice): Boolean =
	uid.batteryState == UIDeviceBatteryState.UIDeviceBatteryStateCharging ||
		uid.batteryState == UIDeviceBatteryState.UIDeviceBatteryStateFull

actual class NetworkMonitor {
	private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
	// Eagerly: stream/download URL builders read `.value` without collecting, so a lazily
	// started flow would stay at its initial value forever.
	private val started = SharingStarted.Eagerly

	actual val status = callbackFlow {
		val monitor = nw_path_monitor_create()

		nw_path_monitor_set_update_handler(monitor) { path ->
			trySend(
				NetworkStatus(
					connected = nw_path_get_status(path) == nw_path_status_satisfied,
					// Apple's expensive flag also covers personal hotspots, constrained = Low
					// Data Mode
					cellular = nw_path_uses_interface_type(path, nw_interface_type_cellular)
						|| nw_path_is_expensive(path)
						|| nw_path_is_constrained(path),
					roaming = nw_path_is_expensive(path)
				)
			)
		}
		nw_path_monitor_set_queue(monitor, dispatch_get_main_queue())
		nw_path_monitor_start(monitor)

		awaitClose { nw_path_monitor_cancel(monitor) }
	}
		.distinctUntilChanged()
		// the monitor answers at once: assume online until it does, as before
		.stateIn(scope, started, NetworkStatus())

	// charge state via UIDevice; enabling battery monitoring is harmless and gives us the
	// current value synchronously after start.
	actual val isCharging = callbackFlow {
		val uid = UIDevice.currentDevice
		uid.batteryMonitoringEnabled = true
		val observer = NSNotificationCenter.defaultCenter.addObserverForName(
			name = UIDeviceBatteryStateDidChangeNotification,
			`object` = uid,
			queue = NSOperationQueue.mainQueue
		) { trySend(chargingState(uid)) }
		trySend(chargingState(uid))
		awaitClose {
			NSNotificationCenter.defaultCenter.removeObserver(observer)
			uid.batteryMonitoringEnabled = false
		}
	}
		.flowOn(Dispatchers.IO)
		.distinctUntilChanged()
		.stateIn(scope, started, chargingState(UIDevice.currentDevice))
}

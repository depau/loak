package eu.depau.loak.domain.manager

import eu.depau.loak.util.instanceHost
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Chrome's Local Network Access permission belongs to the page origin, not the server.
 * `prompt` is enough: the connection that follows this check comes from the user's click,
 * so Chrome asks there. Only `denied` needs the in-app explanation.
 */
@JsFun("""(name, cb) => {
	try {
		navigator.permissions.query({ name }).then(status => cb(status.state), () => cb(''));
	} catch (e) { cb(''); }
}""")
private external fun queryPermissionState(name: String, callback: (String) -> Unit)

actual class PermissionManager {
	actual fun openPermissionsSettings() {}

	actual suspend fun requestLocalNetworkPermission(instanceUrl: String): Boolean {
		val host = instanceHost(instanceUrl)
		val permission = if (host == "localhost" || host.startsWith("127."))
			"loopback-network"
		else
			"local-network"
		val state = suspendCancellableCoroutine<String> { cont ->
			queryPermissionState(permission) { if (cont.isActive) cont.resume(it) }
		}
		// Browsers without the API report ''; let the connection decide there.
		return state != "denied"
	}

	actual suspend fun requestNotificationsPermission(): Boolean = true
}

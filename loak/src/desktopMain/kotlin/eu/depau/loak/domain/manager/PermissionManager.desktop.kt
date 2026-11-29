package eu.depau.loak.domain.manager

/**
 * Desktop: no runtime permission prompts on desktop.
 */
actual class PermissionManager {
	actual fun openPermissionsSettings() {}
	actual suspend fun requestLocalNetworkPermission(_instanceUrl: String): Boolean = true
	actual suspend fun requestNotificationsPermission(): Boolean = true
}

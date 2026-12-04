package eu.depau.loak.di

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

// These installers manage app updates; shell and Android's package installers do not.
private val updatingInstallers = setOf(
	"com.android.vending", // Google Play Store
	"com.aurora.store", // Aurora Store
	"org.fdroid.fdroid", // F-Droid
	"org.fdroid.basic", // F-Droid Basic
	"com.looker.droidify", // Droid-ify
	"com.machiav3lli.fdroid", // Neo Store
	"dev.imranr.obtainium", // Obtainium
	"dev.imranr.obtainium.fdroid", // Obtainium F-Droid
	"dev.bikram.obtainx", // ObtainX
	"dev.thejaustin.obtainiumplus", // Obtainium+
	"dev.thejaustin.obtainiumplus.fdroid", // Obtainium+ F-Droid flavor
	"dev.deminearchiver.materium", // Materium
	"net.xzos.upgradeall", // UpgradeAll
	"com.apkupdater", // APKUpdater
	"com.apkup", // ApkUp
)

internal fun checkForUpdatesByDefault(context: Context): Boolean {
	val manager = context.packageManager
	return try {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			val source = manager.getInstallSourceInfo(context.packageName)
			source.installingPackageName !in updatingInstallers &&
				source.initiatingPackageName !in updatingInstallers
		} else {
			@Suppress("DEPRECATION")
			manager.getInstallerPackageName(context.packageName) !in updatingInstallers
		}
	} catch (_: PackageManager.NameNotFoundException) {
		true
	}
}

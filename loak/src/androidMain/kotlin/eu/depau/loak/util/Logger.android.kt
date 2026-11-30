package eu.depau.loak.util

import android.util.Log

actual object Logger {
	actual fun e(tag: String, msg: String, tr: Throwable?) {
		RecentLogs.add('E', tag, msg, tr)
		Log.e(tag, msg, tr)
		captureSentryError(tr)
	}

	actual fun i(tag: String, msg: String, tr: Throwable?) {
		RecentLogs.add('I', tag, msg, tr)
		Log.i(tag, msg, tr)
	}

	actual fun w(tag: String, msg: String, tr: Throwable?) {
		RecentLogs.add('W', tag, msg, tr)
		Log.w(tag, msg, tr)
	}
}

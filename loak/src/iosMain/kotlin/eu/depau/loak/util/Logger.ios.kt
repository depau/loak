package eu.depau.loak.util

actual object Logger {
	private fun log(tag: String, msg: String, tr: Throwable?) {
		println("[$tag] $msg")
		tr?.printStackTrace()
	}

	actual fun e(tag: String, msg: String, tr: Throwable?) {
		RecentLogs.add('E', tag, msg, tr)
		log(tag, msg, tr)
		captureSentryError(tr)
	}

	actual fun i(tag: String, msg: String, tr: Throwable?) {
		RecentLogs.add('I', tag, msg, tr)
		log(tag, msg, tr)
	}

	actual fun w(tag: String, msg: String, tr: Throwable?) {
		RecentLogs.add('W', tag, msg, tr)
		log(tag, msg, tr)
	}
}

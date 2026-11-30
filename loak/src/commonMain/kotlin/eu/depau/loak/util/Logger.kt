@file:OptIn(kotlin.concurrent.atomics.ExperimentalAtomicApi::class)

package eu.depau.loak.util

import eu.depau.loak.di.captureWebSentryError
import eu.depau.loak.di.isNoiseException
import kotlin.concurrent.atomics.AtomicReference
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

/**
 * Report an error to Sentry (no-op when Sentry isn't initialized / DSN unset).
 * Kept in [Logger] so the four platform implementations can all forward caught
 * errors to Crash Reporting from one place.
 */
fun captureSentryError(throwable: Throwable?) {
	if (throwable == null) return
	// cancellation is control flow, not a bug — never report it
	if (throwable is CancellationException) return
	// expected, already-handled failures (offline, cancelled, unsupported media…):
	// drop at the source so they never reach the send boundary
	if (isNoiseException(throwable)) return
	io.sentry.kotlin.multiplatform.Sentry.captureException(throwable)
	captureWebSentryError(throwable)
}

expect object Logger {
	fun e(tag: String, msg: String, tr: Throwable? = null)
	fun i(tag: String, msg: String, tr: Throwable? = null)
	fun w(tag: String, msg: String, tr: Throwable? = null)
}

/** The app's last [MAX] log lines, for feedback reports. */
internal object RecentLogs {
	private const val MAX = 500
	private val lines = AtomicReference(emptyList<String>())

	fun add(level: Char, tag: String, msg: String, tr: Throwable?) {
		val line = "${Clock.System.now()} $level/$tag: $msg" +
			(tr?.let { "\n" + it.stackTraceToString() } ?: "")
		// ponytail: copies the list on every log line; swap in a circular array if logging ever gets hot
		while (true) {
			val current = lines.load()
			if (lines.compareAndSet(current, (current + line).takeLast(MAX))) return
		}
	}

	fun snapshot(): String = lines.load().joinToString("\n")
}

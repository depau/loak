package eu.depau.loak.di

import io.sentry.kotlin.multiplatform.Sentry
import io.sentry.kotlin.multiplatform.SentryEvent
import io.sentry.kotlin.multiplatform.protocol.Breadcrumb
import com.russhwolf.settings.Settings
import com.russhwolf.settings.get
import io.sentry.kotlin.multiplatform.SentryLevel
import eu.depau.loak.ui.screens.artist.viewmodels.ArtistNotFoundException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import org.koin.mp.KoinPlatformTools
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Sentry error reporting bootstrap. Call as early as possible in the native
 * host's startup (Android Application.onCreate, Swift App.init, Desktop main).
 */
internal const val SENTRY_DSN =
	"https://37ad07c33d8dc6d5191b355a80f23945@o4512187976384512.ingest.de.sentry.io/4512187981889616"

/**
 * Settings key backing the "crash reporting" toggle. Read with the same
 * [com.russhwolf.settings.Settings] store [eu.depau.loak.domain.manager.PreferenceManager]
 * uses (the Koin one, when it exists), so the in-app switch and the boot-time
 * gate always agree. Defaults to true (opt-out).
 */
const val SENTRY_ENABLED_KEY = "crashReportingEnabled"

/**
 * Whether crash reporting to Sentry is active. Consults the Koin-registered
 * [Settings] singleton when Koin is up; before that (Sentry boots before Koin
 * on Android) it falls back to the platform's no-arg [Settings] store, which
 * is the exact store [eu.depau.loak.domain.manager.PreferenceManager] reads on
 * Android/iOS — so the toggle is honored at startup everywhere except desktop,
 * where [initializeSentry] runs after [initKoin] anyway.
 */
fun isSentryEnabled(): Boolean {
	val settings = KoinPlatformTools.defaultContext().getOrNull()?.getOrNull(Settings::class)
		?: Settings()
	return settings.get(SENTRY_ENABLED_KEY, true)
}

/** Releases report to `production`, as they always have; nightlies and dev builds apart. */
internal val SENTRY_ENVIRONMENT = when (LOAK_CHANNEL) {
	"stable" -> "production"
	"nightly" -> "nightly"
	else -> "development"
}

fun initializeSentry() {
	if (isSentryEnabled()) startSentry()
}

/** Starts or stops reporting right away, for the in-app switch: no restart needed. */
internal fun setCrashReportingEnabled(enabled: Boolean) {
	if (!enabled) Sentry.close() else if (!Sentry.isEnabled()) startSentry()
	setWebSentryEnabled(enabled)
}

private fun startSentry() {
	Sentry.init { options ->
		options.dsn = SENTRY_DSN
		options.environment = SENTRY_ENVIRONMENT
		// Attribute issues to the exact build: release = the version, dist = the
		// short git commit baked in at compile time. Every event, including
		// nightlies and dev builds, is traceable back to a commit.
		options.release = LOAK_VERSION
		options.dist = SENTRY_BUILD_COMMIT
		options.attachStackTrace = true
		options.attachThreads = true
		// Never send the host/LAN IP: Sentry fills the `server_name` tag from the
		// machine's resolved name when this is unset (it leaked e.g. 192.168.3.130).
		// The JVM actuals also call setAttachServerName(false) on the native options.
		// Compose Multiplatform on Apple targets: unhandled Kotlin exceptions can
		// otherwise surface as generic C++ crashes instead of useful stack traces.
		options.enableUnhandledCppExceptionMonitoring = false
		// No PII: with it on, Sentry stores each sender's IP address on every event. It still
		// geolocates the sender's city from it; the native beforeSends blank that (see
		// sanitizeJvmEvent, SentryWeb). Android still tags events with the SDK's random
		// per-install id.
		options.sendDefaultPii = false
		// No HTTP client errors either: on Apple (since 0.29) they'd report the user's server
		// answering 5xx, its full request URL (server, username, auth token) included.
		options.enableCaptureFailedRequests = false
		// Performance tracing for the few spans we create (see [traced]). Span names and data
		// are fixed strings/ids/counts we set ourselves: never URLs, usernames or servers.
		// ANR (Android) and app-hang (iOS) detection stay at their defaults (on).
		options.tracesSampleRate = 0.2
		// Never let user data ride out on error reports: Ktor timeout/IO errors
		// embed the full request URL (with the signed auth query params and the
		// user's server address) in their message. Scrub URLs and credential
		// parameters from every event and breadcrumb at the send boundary.
		// KMP beforeSend: on JVM targets (Android/desktop) the SDK's applyKmpEvent
		// never writes exceptions back to the JVM event, so scrubbing there would
		// be dropped; register a native sanitizer instead (see the actuals of
		// registerJvmSentrySanitizer). This one still covers the Apple message path.
		options.beforeSend = ::sanitizeSentryEvent
		options.beforeBreadcrumb = ::sanitizeBreadcrumb
	}
	// JVM-targeted platforms let the raw io.sentry Java/Kotlin event reach the
	// send boundary, so redact there too (covers uncaught-exception and other
	// native-captured events that bypass the KMP wrapper).
	registerJvmSentrySanitizer()
}

/**
 * Scrub URLs and credential parameters from raw JVM `io.sentry` events at the
 * send boundary. No-op expect; Android and desktop JVM register a real
 * `SentryOptions.beforeSend`/`beforeBreadcrumb` in their actuals.
 */
internal expect fun registerJvmSentrySanitizer()

/**
 * The Sentry KMP SDK is a no-op stub on wasmJs, so the web actuals report
 * through `@sentry/browser` instead (see `SentryWeb.kt`). No-ops elsewhere:
 * the KMP calls next to them already report there.
 */
internal expect fun captureWebSentryError(throwable: Throwable)

internal expect fun addWebSentryBreadcrumb(category: String, message: String?, data: Map<String, Any>)

/** Web counterpart of [setCrashReportingEnabled]; no-op elsewhere. */
internal expect fun setWebSentryEnabled(enabled: Boolean)

/** Sends user feedback to Sentry with the current scope; no-op while reporting is off. */
internal expect fun sendSentryFeedback(message: String, email: String?, screenshotPng: ByteArray?, logs: String?)

/**
 * True for exceptions that are expected at runtime and pollute Sentry: offline /
 * transient network failures, cancelled coroutines, unsupported media the player
 * already handles, the desktop hot-reload stale-continuation NoClassDefFoundError,
 * the artist-missing-in-DB sentinel, and the server answering "not allowed" / "nothing
 * here" (the app shows those to the user, so they aren't crash reports).
 * Each one is already handled or logged locally; there is nothing actionable in reporting it.
 *
 * [type] is the exception class name as Sentry records it (fully-qualified for
 * JVM, e.g. `java.net.ConnectException` / `kotlinx.coroutines.JobCancellationException`);
 * [value] is its message, when the exception type alone isn't specific enough
 * (a generic IOException / NoClassDefFoundError is only noise for one message, and a
 * Subsonic error only for the codes the app handles as normal answers).
 *
 * The JVM actuals drop events whose exceptions all match this; the KMP Apple
 * beforeSend can't drop (returns a non-null event), but the connectivity text is
 * still scrubbed by [sanitizeSentryText] there.
 */
internal fun isNoiseEvent(type: String?, value: String?): Boolean {
	if (type == null) return false
	when (type.substringAfterLast('.')) {
		"JobCancellationException",
		"CancellationException",
		"TimeoutCancellationException",
		"DiagnosticCoroutineContextException",
		"ConnectException",
		"SocketTimeoutException",
		// Ktor's own timeouts (LOAK-2Q/38): the server was unreachable, as for the two above
		"ConnectTimeoutException",
		"HttpRequestTimeoutException",
		"UnknownHostException",
		"SocketException",
		"FetchException",
		"ClosedByteChannelException",
		"UnsupportedAudioFileException",
		"ArtistNotFoundException" -> return true
	}
	val v = value ?: return false
	return (type == "java.io.IOException" && v.contains("SETTINGS preface")) ||
		// desktop dev hot-reload only: a stale $...$N continuation class, never a real one
		(type == "java.lang.NoClassDefFoundError" && v.contains("\$")) ||
		// an answer from a working server: the session may not do this, or the library is
		// empty. Shown to the user, nothing to fix in the app (LOAK-3A/2K)
		(type.substringAfterLast('.') == "SubsonicException" &&
			(v.startsWith("UNAUTHORIZED") || v.startsWith("DATA_NOT_FOUND")))
}

/** For raw [Throwable] sources: adapt the class name into [isNoiseEvent]. */
internal fun isNoiseException(ex: Throwable?): Boolean =
	isNoiseEvent(ex?.let { it::class.qualifiedName }, ex?.message)

private fun sanitizeSentryEvent(event: SentryEvent): SentryEvent {
	val breached = mutableListOf<String>()
	fun scrub(s: String?): String? {
		if (s == null) return null
		val c = censorSentryText(s)
		breached += c.breached
		return c.text
	}
	event.message?.let { m ->
		event.message = m.copy(
			message = scrub(m.message),
			params = m.params?.mapTo(mutableListOf()) { scrub(it) ?: it },
			formatted = scrub(m.formatted),
		)
	}
	event.exceptions = event.exceptions.mapNotNull { ex ->
		scrub(ex.value)?.let { ex.copy(value = it) }
	}.toMutableList()
	if (breached.isNotEmpty()) {
		event.setTag(CENSOR_BREACH_TAG, "1")
		reportCensorshipBreach(breached.distinct())
	}
	return event
}

private fun sanitizeBreadcrumb(breadcrumb: Breadcrumb): Breadcrumb {
	breadcrumb.message = breadcrumb.message?.sanitizeSentryText()
	breadcrumb.category = breadcrumb.category?.sanitizeSentryText()
	return breadcrumb
}

/**
 * Starts a Sentry span: a child of [parent] when given, else a new transaction.
 * Returns null where tracing isn't wired up (iOS, web).
 */
internal expect fun startSentrySpan(parent: Any?, op: String, name: String): Any?

internal expect fun finishSentrySpan(span: Any, ok: Boolean, data: Map<String, Any>)

private class CurrentSpan(val span: Any) : AbstractCoroutineContextElement(Key) {
	companion object Key : CoroutineContext.Key<CurrentSpan>
}

/**
 * Runs [block] inside a Sentry span, nested under the caller's [traced] span if any.
 * [block] may put counts/ids into the span data map (never URLs or user data).
 * A failed [Result] or an exception marks the span as failed.
 */
suspend fun <T> traced(
	op: String,
	name: String,
	block: suspend (data: MutableMap<String, Any>) -> T
): T {
	val data = mutableMapOf<String, Any>()
	val span = if (Sentry.isEnabled()) {
		startSentrySpan(currentCoroutineContext()[CurrentSpan]?.span, op, name)
	} else null
	if (span == null) return block(data)
	var ok = false
	try {
		return withContext(CurrentSpan(span)) { block(data) }
			.also { ok = (it as? Result<*>)?.isSuccess ?: true }
	} finally {
		finishSentrySpan(span, ok, data)
	}
}

/** Breadcrumb for an audio transfer; [data] must hold no URLs or user data. */
fun addTransferBreadcrumb(data: Map<String, Any>) {
	if (!Sentry.isEnabled()) return
	Sentry.addBreadcrumb(
		Breadcrumb(level = SentryLevel.INFO, category = "transfer", data = data.toMutableMap())
	)
}

/**
 * Records a user-facing app action as a Sentry breadcrumb so a later crash /
 * error shows how the user got there. [category] groups related crumbs (e.g.
 * `navigation`, `player`, `login`, `downloads`, `sync`, `connectivity`).
 *
 * [message] and [data] go through `sanitizeBreadcrumb`, but **data is never
 * scrubbed by the sanitizer** — keep it to fixed strings, ids and counts.
 * Never pass URLs, hostnames, usernames, server addresses or song metadata.
 */
fun addSentryBreadcrumb(
	category: String,
	message: String? = null,
	data: Map<String, Any> = emptyMap(),
) {
	addWebSentryBreadcrumb(category, message, data)
	if (!Sentry.isEnabled()) return
	Sentry.addBreadcrumb(
		Breadcrumb(
			level = SentryLevel.INFO,
			type = "default",
			message = message,
			category = category,
			data = data.toMutableMap()
		)
	)
}

@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package eu.depau.loak.di

import cocoapods.Sentry.SentryAttachment
import cocoapods.Sentry.SentryFeedback
import cocoapods.Sentry.SentryFeedbackSourceCustom
import cocoapods.Sentry.SentrySDK
import cocoapods.Sentry.captureFeedback
import cocoapods.Sentry.isEnabled
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.dataWithBytes

/**
 * iOS uses the KMP beforeSend (its Cocoa bridge is a separate pipeline from the
 * JVM one that drops exception scrubbing), so no extra native sanitizer is
 * needed here.
 */
internal actual fun registerJvmSentrySanitizer() {}

// ponytail: no tracing here yet; bridge the native SDK's spans when it's needed.
internal actual fun startSentrySpan(parent: Any?, op: String, name: String): Any? = null

internal actual fun finishSentrySpan(span: Any, ok: Boolean, data: Map<String, Any>) {}

// The KMP Apple pipeline scrubs via beforeSend; a layer-2 alert needs a capture
// path that isn't wired until Sentry Cocoa is linked, so this is a no-op.
internal actual fun fireBreachAlert(message: String) {}

internal actual fun captureWebSentryError(throwable: Throwable) {}

internal actual fun addWebSentryBreadcrumb(category: String, message: String?, data: Map<String, Any>) {}

internal actual fun setWebSentryEnabled(enabled: Boolean) {}

internal actual fun sendSentryFeedback(message: String, email: String?, screenshotPng: ByteArray?, logs: String?) {
	if (!SentrySDK.isEnabled()) return
	val attachments = listOfNotNull(
		screenshotPng?.let { SentryAttachment(it.toNSData(), "screenshot.png", "image/png") },
		logs?.let { SentryAttachment(it.encodeToByteArray().toNSData(), "logs.txt", "text/plain") },
	)
	SentrySDK.captureFeedback(SentryFeedback(message, null, email, SentryFeedbackSourceCustom, null, attachments))
}

private fun ByteArray.toNSData(): NSData =
	if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.toULong()) }

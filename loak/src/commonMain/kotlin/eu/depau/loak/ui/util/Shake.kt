package eu.depau.loak.ui.util

import androidx.compose.runtime.Composable
import kotlin.math.sqrt

/** Detects a shake from accelerometer samples in g (gravity included). */
class ShakeDetector(private val onShake: () -> Unit) {
	private val peaks = ArrayDeque<Long>()
	private var above = false
	private var quietUntil = Long.MIN_VALUE

	fun onSample(x: Float, y: Float, z: Float, timeMs: Long) {
		val isAbove = sqrt(x * x + y * y + z * z) > THRESHOLD_G
		// a peak is the rising edge: one long spike counts once
		val peak = isAbove && !above
		above = isAbove
		if (!peak || timeMs < quietUntil) return
		peaks.addLast(timeMs)
		while (timeMs - peaks.first() > WINDOW_MS) peaks.removeFirst()
		if (peaks.size >= PEAKS) {
			peaks.clear()
			quietUntil = timeMs + COOLDOWN_MS
			onShake()
		}
	}

	private companion object {
		const val THRESHOLD_G = 2.7f
		const val PEAKS = 3
		const val WINDOW_MS = 1000
		const val COOLDOWN_MS = 3000
	}
}

/** Calls [onShake] when the device is shaken while the app is in the foreground (Android, iOS). */
@Composable
expect fun ShakeEffect(onShake: () -> Unit)

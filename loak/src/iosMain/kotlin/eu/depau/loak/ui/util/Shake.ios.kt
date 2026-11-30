@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package eu.depau.loak.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.cinterop.useContents
import platform.CoreMotion.CMMotionManager
import platform.Foundation.NSDate
import platform.Foundation.NSOperationQueue
import platform.Foundation.timeIntervalSince1970

@Composable
actual fun ShakeEffect(onShake: () -> Unit) {
	val current by rememberUpdatedState(onShake)
	val motion = remember { CMMotionManager() }
	val detector = remember { ShakeDetector { current() } }
	if (!motion.accelerometerAvailable) return
	LifecycleResumeEffect(motion) {
		motion.accelerometerUpdateInterval = 1.0 / 50
		// already in g
		motion.startAccelerometerUpdatesToQueue(NSOperationQueue.mainQueue) { data, _ ->
			data?.acceleration?.useContents {
				detector.onSample(x.toFloat(), y.toFloat(), z.toFloat(), (NSDate().timeIntervalSince1970 * 1000).toLong())
			}
		}
		onPauseOrDispose { motion.stopAccelerometerUpdates() }
	}
}

package eu.depau.loak.ui.util

import kotlin.test.Test
import kotlin.test.assertEquals

class ShakeDetectorTest {
	private var shakes = 0
	private val detector = ShakeDetector { shakes++ }

	private fun sample(g: Float, t: Long) = detector.onSample(0f, 0f, g, t)

	/** Peaks at 3 g at [times], with 1 g samples 50 ms after each. */
	private fun peaks(vararg times: Long) = times.forEach {
		sample(3f, it)
		sample(1f, it + 50)
	}

	@Test
	fun threeQuickPeaksShakeOnce() {
		peaks(0, 300, 600)
		assertEquals(1, shakes)
	}

	@Test
	fun oneLongSpikeIsOnePeak() {
		repeat(20) { sample(3f, it * 20L) }
		assertEquals(0, shakes)
	}

	@Test
	fun slowPeaksAreNoShake() {
		peaks(0, 1250, 2500)
		assertEquals(0, shakes)
	}

	@Test
	fun cooldownAfterAShake() {
		peaks(0, 300, 600)
		peaks(1500, 1800, 2100)
		assertEquals(1, shakes)
		peaks(4000, 4300, 4600)
		assertEquals(2, shakes)
	}
}

package eu.depau.loak.di

import eu.depau.loak.util.FetchException
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverArtRetryTest {
	@Test
	fun retriesNetworkFailuresOnly() {
		assertTrue(isRetryableCoverArtError(FetchException(Exception("fetch"))))
		assertTrue(isRetryableCoverArtError(IOException("offline")))
		assertFalse(isRetryableCoverArtError(CancellationException()))
		assertFalse(isRetryableCoverArtError(IllegalArgumentException("decode")))
	}

	@Test
	fun retriesThrottlingAndServerErrorsOnly() {
		listOf(408, 425, 429, 500, 502, 503, 504).forEach {
			assertTrue(isRetryableCoverArtStatus(it), "$it should retry")
		}
		listOf(200, 301, 400, 401, 403, 404, 418).forEach {
			assertFalse(isRetryableCoverArtStatus(it), "$it should not retry")
		}
	}
}

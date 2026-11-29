@file:OptIn(ExperimentalCoilApi::class)

package eu.depau.loak.di

import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.disk.DiskCache
import coil3.network.DeDupeConcurrentRequestStrategy
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import coil3.serviceLoaderEnabled
import eu.depau.loak.domain.manager.NetworkStatsManager
import eu.depau.loak.util.LoakHttpClient
import coil3.PlatformContext as CoilPlatformContext

/**
 * Disk cache used by the image loaders.
 *
 * Returns `null` on platforms with no stable on-disk cache (web), which lets
 * Coil fall back to a memory-only cache.
 */
internal expect fun getImageDiskCache(): DiskCache?

fun initializeSingletonImageLoader(
	context: CoilPlatformContext,
	networkStatsManager: NetworkStatsManager,
	coverArtInterceptor: CoverArtInterceptor
): ImageLoader {
	val builder = ImageLoader.Builder(context)
		.components {
			add(coverArtInterceptor)
			// ponytail: getStaticImageLoader's (blend background) traffic isn't counted
			add(KtorNetworkFetcherFactory(
				httpClient = {
					LoakHttpClient { install(networkStatsManager.ktorPlugin) }
				},
				concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() },
			))
		}
		.crossfade(true)
	getImageDiskCache()?.let { builder.diskCache(it) }
	return builder.build()
}

/**
 * image loader which doesn't animate GIFs
 *
 * only used in `BlendBackground.kt` right now
 */
fun getStaticImageLoader(
	context: CoilPlatformContext,
	coverArtInterceptor: CoverArtInterceptor
): ImageLoader {
	val builder = ImageLoader.Builder(context)
		.serviceLoaderEnabled(false)
		.components {
			add(coverArtInterceptor)
			add(KtorNetworkFetcherFactory(concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() }))
		}
		.crossfade(true)
	getImageDiskCache()?.let { builder.diskCache(it) }
	return builder.build()
}

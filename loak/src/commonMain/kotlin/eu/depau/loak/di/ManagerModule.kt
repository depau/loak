package eu.depau.loak.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import eu.depau.loak.util.IoDispatcher
import org.koin.core.module.dsl.createdAtStart
import org.koin.core.module.dsl.onClose
import org.koin.core.module.dsl.onOptions
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import eu.depau.loak.domain.manager.AudioFetcher
import eu.depau.loak.domain.manager.AudioStore
import eu.depau.loak.domain.manager.DownloadManager
import eu.depau.loak.domain.history.CombinedHistory
import eu.depau.loak.domain.history.HistoryFeed
import eu.depau.loak.domain.history.HistorySourceRegistry
import eu.depau.loak.domain.history.KoitoHistorySource
import eu.depau.loak.domain.history.LastFmHistorySource
import eu.depau.loak.domain.history.ListenBrainzHistorySource
import eu.depau.loak.domain.history.ListeningHistory
import eu.depau.loak.domain.history.LocalHistory
import eu.depau.loak.domain.history.RemoteHistory
import eu.depau.loak.domain.manager.ConnectivityManager
import eu.depau.loak.domain.manager.EqualiserManager
import eu.depau.loak.domain.manager.LoginManager
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.domain.manager.PlayLogManager
import eu.depau.loak.domain.manager.QueueSyncManager
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.domain.manager.NavidromeManager
import eu.depau.loak.domain.manager.NetworkStatsManager
import eu.depau.loak.domain.manager.AudioMuseManager
import eu.depau.loak.domain.manager.LidarrManager
import eu.depau.loak.domain.manager.FeatureCatalog
import eu.depau.loak.domain.backup.BackupManager
import eu.depau.loak.domain.manager.SleepTimerManager
import eu.depau.loak.shared.MediaPlayerViewModel
import eu.depau.loak.domain.discover.DeezerClient
import eu.depau.loak.domain.discover.LibraryMatcher
import eu.depau.loak.domain.discover.ListenBrainzClient
import eu.depau.loak.domain.discover.MusicBrainzClient
import eu.depau.loak.domain.discover.PreviewManager
import eu.depau.loak.domain.manager.SnackBarManager
import eu.depau.loak.domain.manager.StorageManager
import eu.depau.loak.domain.manager.SyncManager

/** Platform-supplied default; an absent binding leaves update checks enabled. */
internal class UpdateCheckDefault(val enabled: Boolean)

val managerModule = module {
	single { SleepTimerManager(get<MediaPlayerViewModel>()) }
	single(createdAtStart = true) {
		SyncManager(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()).apply {
			startPeriodicSync()
		}
	}.onOptions { onClose { it?.close() } }
	// eager: resumes queued downloads on startup
	singleOf(::DownloadManager) { createdAtStart() }
		.onOptions { onClose { it?.close() } }
	// `singleOf` here would force `get<HttpClientEngine>()`: SessionManager's optional
	// HTTP-engine test seam (`HttpClientEngine? = null`) isn't DI-registered, so eager
	// resolution blew up LOAK-1Q. An explicit factory that omits the defaulted param
	// resolves nothing extra — production uses Ktor's platform engine, and tests
	// construct SessionManager directly with a MockEngine.
	single { SessionManager(get(), get(), get(), get()) }
	single {
		// looked up on each ping: SessionManager needs this one first, for its client
		ConnectivityManager(get(), get(), ping = {
			val session = get<SessionManager>()
			// signed out there's no server to reach
			if (session.isLoggedIn.value) session.api.ping()
		})
	}
	singleOf(::NavidromeManager)
	single(createdAtStart = true) {
		AudioMuseManager(get()).also { manager -> CoroutineScope(IoDispatcher).launch { manager.start() } }
	}
	single(createdAtStart = true) {
		LidarrManager(get(), get(), get()).also { manager -> CoroutineScope(IoDispatcher).launch { manager.start() } }
	}
	singleOf(::LibraryMatcher)
	single { PreferenceManager(get(), getOrNull<UpdateCheckDefault>()?.enabled ?: true) }
	// Deezer's search API, no auth: queries go straight to api.deezer.com
	single { DeezerClient() }
	// MusicBrainz's identity API: rate-limited, cached; also used for Lidarr adds
	single { MusicBrainzClient() }
	// ListenBrainz's Labs API: similar artists, no auth
	single { ListenBrainzClient() }
	// previews: mediaPlayer resolves lazily to dodge the VM↔manager cycle
	single { PreviewManager(get(), get(), { get() }) }
	singleOf(::SnackBarManager)
	singleOf(::LoginManager)
	singleOf(::EqualiserManager)
	singleOf(::QueueSyncManager)
	singleOf(::FeatureCatalog)
	singleOf(::PlayLogManager)
	// What Quick picks rank on: the local play log, plus whichever remote source is on. The
	// registry resolves the choice per call, so a settings change applies to the next rebuild.
	singleOf(::ListenBrainzHistorySource)
	// engine-seam: the optional engine parameter is defaulted, so it is not resolved by Koin
	single { KoitoHistorySource(get()) }
	single { LastFmHistorySource(get()) }
	single {
		HistorySourceRegistry(
			get(),
			listOf(
				get<ListenBrainzHistorySource>(),
				get<KoitoHistorySource>(),
				get<LastFmHistorySource>()
			)
		)
	}
	single<ListeningHistory> {
		val local = LocalHistory(get())
		val registry = get<HistorySourceRegistry>()
		CombinedHistory { listOfNotNull(local, registry.current()?.let { RemoteHistory(it, get()) }) }
	}
	singleOf(::HistoryFeed)
	singleOf(::NetworkStatsManager)
	// eager: sweeps leftovers and evicts on startup
	single(createdAtStart = true) {
		AudioStore(
			get<StorageManager>().audioStoreDir(), get(), get(), get<SessionManager>().serverKey
		)
	}.onOptions { onClose { it?.close() } }
	singleOf(::AudioFetcher)
	// explicit factory: the manager's optional collaborators are resolved here, not by singleOf
	single {
		BackupManager(
			sessionManager = get(),
			preferenceManager = get(),
			playLogDao = get(),
			downloadCollectionDao = get(),
			manualDownloadDao = get(),
			dbRepository = get(),
			syncManager = get(),
			downloadManager = get(),
			loginManager = get(),
			equaliserManager = get(),
		)
	}
}

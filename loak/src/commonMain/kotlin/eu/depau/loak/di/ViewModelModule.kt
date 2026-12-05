package eu.depau.loak.di

import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.ui.screens.explore.ExploreViewModel
import eu.depau.loak.ui.screens.alchemy.AlchemyViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import eu.depau.loak.domain.models.DomainAlbumListType
import eu.depau.loak.domain.models.DomainArtistListType
import eu.depau.loak.domain.models.DomainFilter
import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.domain.models.DomainSongListType
import eu.depau.loak.ui.components.dialogs.DeletionViewModel
import eu.depau.loak.ui.components.sheets.ChangelogViewModel
import eu.depau.loak.ui.screens.album.viewmodels.AlbumListViewModel
import eu.depau.loak.ui.screens.home.viewmodels.HomeViewModel
import eu.depau.loak.ui.screens.recap.viewmodels.RecapViewModel
import eu.depau.loak.ui.screens.history.viewmodels.HistoryViewModel
import eu.depau.loak.ui.screens.artist.viewmodels.ArtistDetailViewModel
import eu.depau.loak.ui.screens.artist.viewmodels.ArtistListViewModel
import eu.depau.loak.ui.screens.collection.viewmodels.CollectionDetailViewModel
import eu.depau.loak.ui.screens.genre.viewmodels.GenreListViewModel
import eu.depau.loak.ui.screens.lyrics.viewmodels.LyricsScreenViewModel
import eu.depau.loak.ui.screens.nowPlaying.viewmodels.NowPlayingViewModel
import eu.depau.loak.ui.screens.playlist.viewmodels.PlaylistCreateDialogViewModel
import eu.depau.loak.ui.screens.playlist.viewmodels.PlaylistListViewModel
import eu.depau.loak.ui.screens.playlist.viewmodels.PlaylistUpdateDialogViewModel
import eu.depau.loak.ui.screens.radio.viewmodels.RadioCreateDialogViewModel
import eu.depau.loak.ui.screens.radio.viewmodels.RadioListViewModel
import eu.depau.loak.ui.screens.search.viewmodels.SearchViewModel
import eu.depau.loak.ui.screens.discover.viewmodels.DiscoverSearchViewModel
import eu.depau.loak.ui.screens.discover.viewmodels.DiscoverAlbumViewModel
import eu.depau.loak.ui.screens.discover.viewmodels.DiscoverArtistViewModel
import eu.depau.loak.ui.screens.discover.viewmodels.DiscoverHomeViewModel
import eu.depau.loak.ui.screens.discover.viewmodels.DiscoverListViewModel
import eu.depau.loak.ui.screens.discover.DiscoverListType
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.ui.screens.settings.viewmodels.LyricsPriorityViewModel
import eu.depau.loak.ui.screens.settings.viewmodels.NavtabsViewModel
import eu.depau.loak.ui.screens.settings.viewmodels.NetworkStatsViewModel
import eu.depau.loak.ui.screens.settings.viewmodels.SettingsDataStorageViewModel
import eu.depau.loak.ui.screens.backup.BackupSession
import eu.depau.loak.ui.screens.share.viewmodels.ShareDialogViewModel
import eu.depau.loak.ui.screens.share.viewmodels.ShareListViewModel
import eu.depau.loak.ui.screens.song.viewmodels.SongDetailViewModel
import eu.depau.loak.ui.screens.song.viewmodels.SongListViewModel
import eu.depau.loak.ui.viewmodel.RootViewModel

val viewModelModule = module {
	// a song, artist, playlist, mood or radio to start from, or nothing
	viewModel { params -> AlchemyViewModel(params.getOrNull(), get(), get()) }

	// no parameter: Home; a genre name: that genre's page
	viewModel { params ->
		HomeViewModel(
			fixedGenre = params.getOrNull(),
			repository = get(),
			songRepository = get(),
			player = get(),
			snackBarManager = get(),
			sessionManager = get(),
			syncManager = get()
		)
	}

	viewModel { (artistId: String) ->
		ArtistDetailViewModel(
			artistId = artistId,
			repository = get(),
			artistRepository = get(),
			songRepository = get(),
			albumRepository = get(),
			artistDao = get(),
			downloadManager = get(),
			snackBarManager = get(),
			syncManager = get(),
			connectivityManager = get()
		)
	}

	viewModel { (song: DomainSong?) ->
		LyricsScreenViewModel(
			song = song,
			repository = get(),
			snackBarManager = get()
		)
	}

	viewModel { (songs: List<DomainSong>, playlistToExclude: String?) ->
		PlaylistUpdateDialogViewModel(
			songs = songs,
			playlistToExclude = playlistToExclude,
			playlistRepository = get(),
			playlistDao = get(),
			snackBarManager = get(),
			preferenceManager = get()
		)
	}

	viewModel { params ->
		AlbumListViewModel(
			initialListType = params.getOrNull<DomainAlbumListType>(),
			initialFilters = params.getOrNull<Set<DomainFilter>>(),
			repository = get(),
			sessionManager = get(),
			preferenceManager = get(),
			syncManager = get()
		)
	}
	viewModel { params ->
		SongListViewModel(
			initialListType = params.getOrNull<DomainSongListType>(),
			initialFilters = params.getOrNull<Set<DomainFilter>>(),
			repository = get(),
			downloadManager = get(),
			sessionManager = get(),
			preferenceManager = get(),
			connectivityManager = get(),
			syncManager = get()
		)
	}
	viewModel { params ->
		ArtistListViewModel(
			initialListType = params.getOrNull<DomainArtistListType>(),
			initialFilters = params.getOrNull<Set<DomainFilter>>(),
			repository = get(),
			albumDao = get(),
			sessionManager = get(),
			preferenceManager = get(),
			connectivityManager = get()
		)
	}
	viewModelOf(::SearchViewModel)
	viewModelOf(::DiscoverSearchViewModel)
	viewModel { (key: Screen.DiscoverAlbum) -> DiscoverAlbumViewModel(key, get(), get(), get()) }
	viewModel { (key: Screen.DiscoverArtist) -> DiscoverArtistViewModel(key, get(), get(), get(), get()) }
	viewModelOf(::DiscoverHomeViewModel)
	viewModelOf(::RecapViewModel)
	viewModelOf(::HistoryViewModel)
	viewModel { (type: DiscoverListType) -> DiscoverListViewModel(type, get(), get(), get(), get(), get(), get(), get()) }
	// `viewModelOf` would resolve every constructor param, including the optional
	// test seams (`ioDispatcher`, `libraryLoader`) that are never DI-registered,
	// throwing NoDefinitionFoundException on the Explore screen (LOAK-1W). An
	// explicit factory that omits the defaulted params resolves only real deps.
	viewModel { ExploreViewModel(get(), get(), get(), get()) }
	viewModelOf(::GenreListViewModel)
	viewModelOf(::RadioListViewModel)
	viewModelOf(::RadioCreateDialogViewModel)
	viewModelOf(::PlaylistListViewModel)
	viewModelOf(::ShareListViewModel)
	viewModelOf(::DeletionViewModel)
	viewModelOf(::ShareDialogViewModel)
	viewModel { (songs: List<DomainSong>) ->
		PlaylistCreateDialogViewModel(
			songs = songs,
			playlistDao = get(),
			playlistRepository = get(),
			snackBarManager = get()
		)
	}
	viewModel { params ->
		CollectionDetailViewModel(
			collectionId = params.get(),
			repository = get(),
			songRepository = get(),
			albumRepository = get(),
			downloadManager = get(),
			sessionManager = get(),
			snackBarManager = get(),
			syncManager = get(),
			playlistRepository = get(),
			preferenceManager = get<PreferenceManager>(),
			connectivityManager = get()
		)
	}
	viewModelOf(::SongDetailViewModel)
	viewModelOf(::SettingsDataStorageViewModel)
	viewModelOf(::NetworkStatsViewModel)
	viewModelOf(::ChangelogViewModel)
	viewModel { params ->
		NowPlayingViewModel(
			player = params.get(),
			songRepository = get()
		)
	}
	viewModelOf(::NavtabsViewModel)
	viewModelOf(::LyricsPriorityViewModel)
	single { RootViewModel() }
	// what the backup flow carries between its screens, in memory only
	single { BackupSession() }
}

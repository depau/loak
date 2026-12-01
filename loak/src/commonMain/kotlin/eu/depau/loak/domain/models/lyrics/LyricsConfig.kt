package eu.depau.loak.domain.models.lyrics

import kotlinx.serialization.Serializable

@Serializable
data class LyricsConfig(
	val providers: List<LyricsProvider>,
	val lyricsPlusMirrors: List<String>,
	val lrcLibBaseUrl: String,
	val version: Int
) {
	companion object {
		const val KEY = "lyricsConfig"
		// 2: added Musixmatch. The third-party providers start disabled: they get the song's
		// details, so the user turns them on. Defaults changed without a version bump on purpose,
		// so a config someone saved keeps their choices.
		const val VERSION = 2
		val Default = LyricsConfig(
			providers = listOf(
				LyricsProvider(LyricsProvider.Id.SUBSONIC, true),
				LyricsProvider(LyricsProvider.Id.MUSIXMATCH, false),
				LyricsProvider(LyricsProvider.Id.LRCLIB, false),
				LyricsProvider(LyricsProvider.Id.LYRICS_PLUS, false)
			),
			lyricsPlusMirrors = listOf(
				"https://lyricsplus.atomix.one",
				"https://lyricsplus.binimum.org",
				"https://lyricsplus.prjktla.my.id",
				"https://lyrics-plus-backend.vercel.app",
				"https://lyricsplus-seven.vercel.app",
				"https://lyricsplus.prjktla.workers.dev"
			),
			lrcLibBaseUrl = "https://lrclib.net/api/search",
			version = VERSION
		)
	}
}

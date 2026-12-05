package eu.depau.loak.domain.history

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * [koitoRecap] against Koito's `/summary` and `/listen-activity` as Koito sends them, in its
 * current shape and in the one older servers still answer with.
 */
class KoitoRecapTest {
	private val zone = TimeZone.UTC
	private val base = "https://koito.example"

	/** 2024-03-10 12:00 UTC. */
	private val now = Instant.parse("2024-03-10T12:00:00Z")
	private val spans = recapSpans(RecapPeriod.Month, now, zone, Instant.fromEpochSeconds(0), rolling = true)

	private fun json(body: String): JsonElement = Json.parseToJsonElement(body.trimIndent())

	private fun images(id: String) =
		"""{"xs":"/image/$id/xs.webp","small":"/image/$id/small.webp","medium":"/image/$id/medium.webp",
		"large":"/image/$id/large.webp","xl":"/image/$id/xl.webp"}"""

	/** `/summary` as Koito 0.3 and later send it: ranked items, sized image paths. */
	private val summary = json(
		"""
		{"top_artists":[{"item":{"id":12,"musicbrainz_id":"a74b1b7f-71a5-4011-9441-d0b5e4122711",
			"name":"Radiohead","aliases":["Radiohead"],"image":${images("3f1c2a9e-1111-4c8e-9a43-0c6d5a1b2c3d")},
			"listen_count":42,"time_listened":9876,"first_listen":1700000000,"all_time_rank":1},"rank":1},
			{"item":{"id":13,"musicbrainz_id":null,"name":"Unknown Band","aliases":[],
			"image":${images("00000000-0000-0000-0000-000000000000")},"listen_count":3,"time_listened":600,
			"first_listen":1709000000,"all_time_rank":80},"rank":2}],
		"top_albums":[{"item":{"id":7,"musicbrainz_id":null,"title":"In Rainbows",
			"image":${images("aa1c2a9e-1111-4c8e-9a43-0c6d5a1b2c3d")},
			"artists":[{"id":12,"name":"Radiohead"},{"id":14,"name":"Someone"}],"is_various_artists":false,
			"listen_count":20,"time_listened":4000,"first_listen":1700000000,"all_time_rank":2},"rank":1}],
		"top_tracks":[{"item":{"id":99,"title":"Reckoner","artists":[{"id":12,"name":"Radiohead"}],
			"musicbrainz_id":"0b9a1c2d-3e4f-5a6b-7c8d-9e0f1a2b3c4d","listen_count":9,"duration":290,
			"image":${images("aa1c2a9e-1111-4c8e-9a43-0c6d5a1b2c3d")},"album_id":7,"time_listened":2610,
			"first_listen":1700000000,"all_time_rank":3},"rank":1}],
		"minutes_listened":1234,"avg_minutes_listened_per_day":41,"plays":321,"avg_plays_per_day":10.7,
		"unique_tracks":150,"unique_albums":40,"unique_artists":25,"new_tracks":30,"new_albums":5,
		"new_artists":4}
		"""
	) as JsonObject

	private val previous = json(
		"""
		{"top_artists":[],"top_albums":[],"top_tracks":[],"minutes_listened":600,
		"avg_minutes_listened_per_day":20,"plays":200,"avg_plays_per_day":6.6,"unique_tracks":90,
		"unique_albums":30,"unique_artists":20,"new_tracks":10,"new_albums":2,"new_artists":1}
		"""
	) as JsonObject

	private val activity = json(
		"""
		{"activity":[{"start_time":"2024-02-09T00:00:00Z","listens":7},
			{"start_time":"2024-03-09T00:00:00Z","listens":5},
			{"start_time":"2024-03-10T00:00:00Z","listens":2}],
		"streak":2}
		"""
	)

	@Test
	fun `totals are koito's own figures`() {
		val recap = koitoRecap(summary, previous, activity, spans, zone, base)
		assertEquals("koito", recap.sourceId)
		assertEquals(RecapTotals(321, 1234.minutes, 150, 25, newArtists = 4), recap.totals)
		assertEquals(RecapTotals(200, 600.minutes, 90, 20, newArtists = null), recap.previous)
	}

	@Test
	fun `top entries carry koito's names and images and ids but no library id`() {
		val recap = koitoRecap(summary, previous, activity, spans, zone, base)
		val (radiohead, unknown) = recap.topArtists
		assertEquals("Radiohead", radiohead.title)
		assertEquals(42, radiohead.plays)
		assertEquals("a74b1b7f-71a5-4011-9441-d0b5e4122711", radiohead.mbid)
		assertEquals("$base/image/3f1c2a9e-1111-4c8e-9a43-0c6d5a1b2c3d/medium.webp", radiohead.coverArtId)
		assertNull(radiohead.id)
		// Koito's "no image" id is no image, not its placeholder
		assertNull(unknown.coverArtId)
		assertNull(unknown.mbid)

		val album = recap.topAlbums.single()
		assertEquals("In Rainbows", album.title)
		assertEquals("Radiohead", album.subtitle)
		assertEquals(20, album.plays)

		val track = recap.topTracks.single()
		assertEquals("Reckoner", track.title)
		assertEquals("Radiohead", track.subtitle)
		assertEquals("0b9a1c2d-3e4f-5a6b-7c8d-9e0f1a2b3c4d", track.mbid)
		assertNull(track.song)
	}

	@Test
	fun `the grid is koito's days with the rolling month marked`() {
		val recap = koitoRecap(summary, previous, activity, spans, zone, base)
		val days = recap.activity.associateBy { it.date }
		assertEquals(27 * 7, recap.activity.size)
		assertEquals(LocalDate(2024, 3, 10), recap.activity.last().date)
		assertEquals(2, days.getValue(LocalDate(2024, 3, 10)).plays)
		assertEquals(5, days.getValue(LocalDate(2024, 3, 9)).plays)
		assertEquals(0, days.getValue(LocalDate(2024, 3, 8)).plays)
		// the last month runs from 10 February, as Koito's "Month" does
		assertEquals(true, days.getValue(LocalDate(2024, 2, 10)).inPeriod)
		assertEquals(false, days.getValue(LocalDate(2024, 2, 9)).inPeriod)
		assertEquals(7, days.getValue(LocalDate(2024, 2, 9)).plays)
	}

	@Test
	fun `rolling spans count back from now and compare with the span before`() {
		assertEquals(RecapSpan(Instant.parse("2024-02-10T12:00:00Z").epochSeconds, now.epochSeconds + 1), spans.current)
		assertEquals(
			RecapSpan(Instant.parse("2024-01-10T12:00:00Z").epochSeconds, Instant.parse("2024-02-10T12:00:00Z").epochSeconds),
			spans.previous
		)
		val week = recapSpans(RecapPeriod.Week, now, zone, Instant.fromEpochSeconds(0), rolling = true)
		assertEquals(Instant.parse("2024-03-03T12:00:00Z").epochSeconds, week.current.start)
		assertNull(recapSpans(RecapPeriod.All, now, zone, Instant.fromEpochSeconds(0), rolling = true).previous)
	}

	@Test
	fun `older koito answers bare items and image ids and a bare activity list`() {
		val old = json(
			"""
			{"top_artists":[{"id":3,"musicbrainz_id":null,"name":"Boards of Canada","aliases":[],
				"image":"5b2c2a9e-2222-4c8e-9a43-0c6d5a1b2c3d","listen_count":11,"time_listened":0,
				"first_listen":0}],
			"top_albums":[],"top_tracks":[{"id":5,"title":"Roygbiv","artists":[{"id":3,"name":"Boards of Canada"}],
				"musicbrainz_id":null,"listen_count":4,"duration":150,"image":null,"album_id":2,
				"time_listened":0,"first_listen":0}],
			"minutes_listened":60,"avg_minutes_listened_per_day":2,"plays":30,"avg_plays_per_day":1.0,
			"unique_tracks":12,"unique_albums":4,"unique_artists":3,"new_tracks":0,"new_albums":0,"new_artists":0}
			"""
		) as JsonObject
		val days = json("""[{"start_time":"2024-03-10T00:00:00-05:00","listens":3}]""")
		val recap = koitoRecap(old, null, days, spans, zone, base)
		val artist = recap.topArtists.single()
		assertEquals("Boards of Canada", artist.title)
		assertEquals("$base/images/medium/5b2c2a9e-2222-4c8e-9a43-0c6d5a1b2c3d", artist.coverArtId)
		assertNull(recap.topTracks.single().coverArtId)
		assertEquals(30, recap.totals.plays)
		assertNull(recap.previous)
		// a day is its own date, whatever offset Koito wrote it with
		assertEquals(3, recap.activity.last().plays)
	}
}

package eu.depau.loak.domain.history

import eu.depau.loak.di.recordPiiServer
import eu.depau.loak.di.recordPiiIdentifier
import eu.depau.loak.domain.discover.USER_AGENT
import eu.depau.loak.domain.manager.PreferenceManager
import eu.depau.loak.util.IoDispatcher
import eu.depau.loak.util.Logger
import eu.depau.loak.util.LoakHttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** The largest page Koito serves; asking for more gets the default instead. */
private const val PAGE_SIZE = 500

/** How far back to page before giving up, so an odd `has_next_page` cannot loop forever. */
private const val MAX_PAGES = 6

/** The image id Koito gives an item it has no image for. */
private const val NO_IMAGE = "00000000-0000-0000-0000-000000000000"

private fun JsonObject.str(key: String) =
	this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.int(key: String) = this[key]?.jsonPrimitive?.intOrNull ?: 0

/**
 * Where a Koito item's image is, from [base]: an `image` of sized paths since Koito 0.3, a bare
 * image id before it. Null when it has none.
 */
private fun koitoImage(base: String, image: JsonElement?): String? {
	val path = when (image) {
		is JsonObject -> image.str("medium")
		is JsonPrimitive -> image.contentOrNull?.takeIf { it.isNotBlank() }
			?.let { "/images/medium/$it" }
		else -> null
	}
	if (path == null || NO_IMAGE in path) return null
	return if ("://" in path) path else base + path
}

/**
 * A Recap out of Koito's own figures, so it shows what Koito's pages show: [current] and
 * [previous] are its `/summary` for [RecapSpans.current] and [RecapSpans.previous], [activity]
 * its `/listen-activity` by day for the grid. Pure, so the wire shapes can be tested.
 *
 * The top entries are Koito's (names, images from [base], its MusicBrainz ids), with no library
 * id: finding them in the library is up to the caller.
 */
fun koitoRecap(
	current: JsonObject,
	previous: JsonObject?,
	activity: JsonElement,
	spans: RecapSpans,
	zone: TimeZone,
	base: String
): RecapData {
	fun totals(summary: JsonObject, newArtists: Int?) = RecapTotals(
		plays = summary.int("plays"),
		listened = summary.int("minutes_listened").minutes,
		tracks = summary.int("unique_tracks"),
		artists = summary.int("unique_artists"),
		newArtists = newArtists
	)

	/** One of the summary's top lists: `{item, rank}` pairs in newer Koito, bare items in older. */
	fun top(key: String, entry: (JsonObject) -> RecapEntry?) =
		(current[key] as? JsonArray).orEmpty()
			.mapNotNull { it as? JsonObject }
			.map { ranked -> ranked["item"] as? JsonObject ?: ranked }
			.mapNotNull(entry)

	fun JsonObject.firstArtist() = (this["artists"] as? JsonArray)
		?.firstNotNullOfOrNull { (it as? JsonObject)?.str("name") }

	fun JsonObject.entry(title: String?, subtitle: String?) = title?.let {
		RecapEntry(
			id = null,
			title = it,
			subtitle = subtitle,
			coverArtId = koitoImage(base, this["image"]),
			plays = int("listen_count"),
			mbid = str("musicbrainz_id")
		)
	}

	// `{activity, streak}` since Koito 0.3, the bare list of days before it. A day is a bucket
	// starting at midnight wherever Koito put it, so its date is the one it is written with.
	val days = when (activity) {
		is JsonObject -> activity["activity"] as? JsonArray
		is JsonArray -> activity
		else -> null
	}.orEmpty().mapNotNull { day ->
		val obj = day as? JsonObject ?: return@mapNotNull null
		val date = obj.str("start_time")?.take(10)
			?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
		date?.let { it to obj.int("listens") }
	}.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }

	return RecapData(
		period = spans.period,
		sourceId = "koito",
		unreadable = emptyList(),
		totals = totals(current, newArtists = current.int("new_artists")),
		previous = previous?.let { totals(it, newArtists = null) },
		activity = activityGrid(days, spans, zone),
		topArtists = top("top_artists") { it.entry(it.str("name"), subtitle = null) },
		topAlbums = top("top_albums") { it.entry(it.str("title"), it.firstArtist()) },
		topTracks = top("top_tracks") { it.entry(it.str("title"), it.firstArtist()) }
	)
}

/**
 * Maps one Koito listen, its image read from [base]. Null without a timestamp, a title or an
 * artist — Koito fills all three in, but a partial response should not put a blank row into the
 * ranking. Pure, so it can be tested without the network.
 */
fun koitoListenOf(item: JsonObject, base: String): RemoteListen? {
	val time = item["time"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
		?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
	val track = item["track"] as? JsonObject ?: return null
	val title = track["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
	val artist = (track["artists"] as? JsonArray)?.firstNotNullOfOrNull { entry ->
		(entry as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
	} ?: return null
	return RemoteListen(
		title = title,
		artist = artist,
		at = time.epochSeconds,
		imageUrl = koitoImage(base, track["image"])
	)
}

/**
 * Koito, the self-hosted scrobbler: reads the user's own listens off its web API.
 *
 * Koito is *not* a ListenBrainz server — it accepts listens over ListenBrainz's submit
 * endpoint but only ever answers on its own `/apis/web/v1/listens`, paged by hand. Its
 * listens carry a title and artists but no MusicBrainz id, so matching falls back to the
 * name index. The Recap does not count listens at all: it reads Koito's own totals ([recap]).
 *
 * [engine] defaults to Ktor's platform engine; tests can inject a MockEngine.
 */
class KoitoHistorySource(
	private val preferenceManager: PreferenceManager,
	engine: HttpClientEngine? = null
) : RemoteHistorySource {
	private val json = Json { ignoreUnknownKeys = true }

	private val client = LoakHttpClient(engine) { userAgentConfig() }

	private fun HttpClientConfig<*>.userAgentConfig() {
		defaultRequest { header("User-Agent", USER_AGENT) }
	}

	override val id = "koito"

	override val isConfigured get() = preferenceManager.koitoUrl.isNotBlank() &&
		preferenceManager.koitoApiKey.isNotBlank()

	/**
	 * Whether Koito at [url] takes [key], and how many listens it holds, before saving them:
	 * one listen's page, which also says the total.
	 */
	suspend fun check(url: String, key: String): HistoryCheck = withContext(IoDispatcher) {
		// not saved yet, so not known to the Sentry censor until now
		recordPiiServer("koito", url)
		recordPiiIdentifier(key)
		val response = try {
			client.get("${url.trim().trimEnd('/')}/apis/web/v1/listens") {
				header(HttpHeaders.Authorization, "Token ${key.trim()}")
				parameter("limit", 1)
			}
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.w(TAG, "could not reach Koito", e)
			return@withContext HistoryCheck.Unreachable
		}
		if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
			return@withContext HistoryCheck.Rejected
		}
		val body = response.takeIf { it.status.isSuccess() }
			?.let { runCatching { json.parseToJsonElement(it.bodyAsText()) }.getOrNull() as? JsonObject }
			?.takeIf { "items" in it }
			?: return@withContext HistoryCheck.Unexpected
		HistoryCheck.Connected(body["total_record_count"]?.jsonPrimitive?.longOrNull)
	}

	/**
	 * A Recap read off Koito's own aggregates rather than re-counted from its listens: the
	 * figures, top lists and activity Koito's pages show for the same span. Null when Koito
	 * cannot be read.
	 */
	suspend fun recap(spans: RecapSpans, zone: TimeZone): RecapData? = withContext(IoDispatcher) {
		val base = preferenceManager.koitoUrl.trim().trimEnd('/')
		val key = preferenceManager.koitoApiKey.trim()
		if (base.isBlank() || key.isBlank()) return@withContext null

		// All is Koito's own "all time", which no from/to spells: a zero `from` means "unset"
		fun window(span: RecapSpan) =
			if (spans.period == RecapPeriod.All) mapOf("period" to "all_time", "tz" to zone.id)
			// Koito's span includes both ends
			else mapOf("from" to span.start, "to" to span.end - 1, "tz" to zone.id)

		coroutineScope {
			val current = async { get(base, key, "summary", window(spans.current)) }
			val previous = spans.previous?.let { async { get(base, key, "summary", window(it)) } }
			val activity = async {
				val days = mapOf("step" to "day", "range" to ACTIVITY_DAYS, "tz" to zone.id)
				get(base, key, "listen-activity", days)
			}
			koitoRecap(
				current.await() as? JsonObject ?: return@coroutineScope null,
				previous?.let { it.await() as? JsonObject ?: return@coroutineScope null },
				activity.await() ?: return@coroutineScope null,
				spans,
				zone,
				base
			)
		}
	}

	/** GET [path] of Koito's web API. Null on anything that stops it, logged so the reason stays. */
	private suspend fun get(
		base: String,
		key: String,
		path: String,
		params: Map<String, Any>
	): JsonElement? {
		val response = try {
			client.get("$base/apis/web/v1/$path") {
				header(HttpHeaders.Authorization, "Token $key")
				params.forEach { (name, value) -> parameter(name, value) }
			}
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			Logger.w(TAG, "could not read $path from Koito", e)
			return null
		}
		// Koito is behind whatever the user put in front of it: a wrong URL, a reverse proxy
		// that does not know the host, a key it will not take
		if (!response.status.isSuccess()) {
			Logger.w(TAG, "Koito answered ${response.status} for $path")
			return null
		}
		return runCatching { json.parseToJsonElement(response.bodyAsText()) }.getOrNull()
			?: run {
				Logger.w(TAG, "Koito answered something that is not JSON for $path")
				null
			}
	}

	override suspend fun recentListens(from: Long, to: Long, limit: Int): List<RemoteListen>? =
		withContext(IoDispatcher) {
			val base = preferenceManager.koitoUrl.trim().trimEnd('/')
			val key = preferenceManager.koitoApiKey.trim()
			if (base.isBlank() || key.isBlank()) return@withContext null

			suspend fun fetchPage(number: Int) = get(
				base,
				key,
				"listens",
				mapOf(
					"limit" to minOf(limit, PAGE_SIZE),
					"page" to number,
					// Koito takes a zero `from` for no span at all, and ignores `to` with it
					"from" to from.coerceAtLeast(1),
					"to" to to
				)
			) as? JsonObject

			val listens = mutableListOf<RemoteListen>()
			var page = 1
			while (listens.size < limit && page <= MAX_PAGES) {
				// the first page never arrived: the source cannot be read at all. A later one
				// failing still leaves the pages before it.
				val body = fetchPage(page) ?: return@withContext if (page == 1) null else listens.take(limit)
				val items = (body["items"] as? JsonArray)
					?.mapNotNull { (it as? JsonObject)?.let { item -> koitoListenOf(item, base) } }
					.orEmpty()
				listens += items
				if (items.isEmpty() || body["has_next_page"]?.jsonPrimitive?.booleanOrNull != true) break
				page++
			}
			listens.take(limit)
		}

	private companion object {
		const val TAG = "KoitoHistorySource"
	}
}

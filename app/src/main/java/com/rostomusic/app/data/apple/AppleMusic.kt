package com.rostomusic.app.data.apple

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * An animated cover or banner: an HLS (.m3u8) video, the shape it was made for, and Apple's still of
 * its first frame (shown while the video starts, so nothing visibly changes when it plays).
 */
data class MotionVideo(val url: String, val aspect: Float, val preview: String? = null)

/** One upcoming show, with its time in the venue's own time zone. */
data class Concert(
    val id: String,
    val city: String,
    val venue: String,
    val startMs: Long,
    val timeZone: String,
    val url: String,
)

/** The artist on Apple Music: id, official photo (URL ready to load) and moving portrait when there is one. */
data class AppleArtist(val id: String, val photo: String?, val video: MotionVideo?)

/** What the app knows of a local song or album, to find it on Apple Music. */
data class AppleQuery(
    val album: String,
    val albumArtist: String,
    val artist: String,
    val title: String = "",
    val durationMs: Long = 0,
    val isrc: String = "",
    val upc: String = "",
)

/** A song as Apple Music lists it. */
data class AppleTrack(
    val id: String,
    val name: String,
    val artist: String,
    val albumName: String,
    val albumArtist: String,
    val trackNumber: Int,
    val discNumber: Int,
    val durationMs: Long,
    val isrc: String,
    val composer: String,
    val genre: String,
    val releaseDate: String,
    val explicit: Boolean,
    val albumId: String,
    /** Cover template ({w}x{h}), for showing search results. */
    val artwork: String = "",
)

/** An album as Apple Music lists it, with its songs when they were asked for. */
data class AppleAlbum(
    val id: String,
    val name: String,
    val artist: String,
    val releaseDate: String,
    val genre: String,
    val label: String,
    val copyright: String,
    val upc: String,
    val trackCount: Int,
    val compilation: Boolean,
    /** Template with {w} and {h}; see [AppleMusic.artwork]. */
    val artworkTemplate: String,
    val tracks: List<AppleTrack> = emptyList(),
) {
    val discCount: Int get() = tracks.maxOfOrNull { it.discNumber }?.coerceAtLeast(1) ?: 1
}

/** How sure a match is: by identifier, by names and length, or only roughly. */
enum class Confidence { EXACT, LIKELY, DOUBTFUL }

/**
 * Apple Music, as Mornye's Apple Music extension reads it: the token that music.apple.com uses for
 * itself, the web catalogue API (search, albums, songs, animated covers), the artist's concerts page,
 * and lyrics through the relays Mornye uses (Paxsenix, then Zarz). None of this is an official API:
 * any of it can stop working, so callers treat every failure as "nothing for now".
 *
 * The catalogue is searched in the US storefront first (the largest, as Mornye does), then in the
 * phone's own country. Answers, including a real "not found", are cached on the phone; a network or
 * token failure is never cached, so the next visit tries again.
 */
@Singleton
class AppleMusic @Inject constructor(@ApplicationContext private val context: Context) {
    private val dir = File(context.filesDir, "apple4").apply {
        mkdirs()
        // Older caches are dropped once: 1.10.0 saved failures as "not found", 1.11.0 kept no first-frame
        // image, 1.12.0 matched one album edition only (its "no animation" answers are asked again).
        for (old in listOf("apple", "apple2", "apple3")) File(context.filesDir, old).takeIf { it.exists() }?.deleteRecursively()
    }
    private val tokenLock = Mutex()
    @Volatile private var token: String? = null
    @Volatile private var tokenExpiry = 0L

    private val local: String = Locale.getDefault().country.lowercase(Locale.ROOT).takeIf { it.length == 2 } ?: "us"
    private val storefronts = listOf("us", local).distinct()

    // ---- Animated covers and artists --------------------------------------------------------

    /** The album's animated cover (tall first), or null when Apple has none or could not be reached. */
    suspend fun albumVideo(q: AppleQuery): MotionVideo? = cached("album|${q.album}|${q.albumArtist.ifBlank { q.artist }}", LONG) {
        // Apple often animates one edition only (standard, deluxe, explicit, clean…): the closest
        // editions are read in one request and the first one with a video wins.
        val ids = findAlbumCandidates(q).map { it.first }.take(4)
        val name = "« ${q.album} » (${q.albumArtist.ifBlank { q.artist }})"
        if (ids.isEmpty()) {
            com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : album introuvable chez Apple")
            return@cached JSONObject()
        }
        val found = HashMap<String, MotionVideo?>()
        for (sf in storefronts) {
            val missing = ids.filter { it !in found }
            if (missing.isEmpty()) break
            val data = api(sf, "albums?ids=${missing.joinToString(",")}&extend=editorialVideo")?.optJSONArray("data") ?: continue
            for (i in 0 until data.length()) {
                val o = data.optJSONObject(i) ?: continue
                found[o.optString("id")] = o.optJSONObject("attributes")?.optJSONObject("editorialVideo")?.let { pickVideo(it, ALBUM_KEYS) }
            }
        }
        val id = ids.firstOrNull { found[it] != null } ?: ids.first()
        val video = found[id]
        com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : éditions ${ids.joinToString()} → " + if (video != null) "animée ($id)" else "aucune animation")
        JSONObject().put("id", id).apply { video?.let { put("url", it.url).put("aspect", it.aspect.toDouble()).put("preview", it.preview.orEmpty()) } }
    }?.let { albumFromCache(it) }

    private fun albumFromCache(o: JSONObject): MotionVideo? = o.optString("url").takeIf { it.isNotEmpty() }?.let {
        MotionVideo(it, o.optDouble("aspect", 0.75).toFloat(), o.optString("preview").takeIf { p -> p.isNotEmpty() })
    }

    /** The album's animated cover when already saved on the phone, without waiting (null: unknown or none). */
    fun peekAlbumVideo(album: String, albumArtist: String, artist: String): MotionVideo? = runCatching {
        val o = JSONObject(File(dir, hash("album|$album|${albumArtist.ifBlank { artist }}") + ".json").readText())
        o.optJSONObject("v")?.let { albumFromCache(it) }
    }.getOrNull()

    /** The artist's moving portrait when already saved on the phone, without waiting. */
    fun peekArtistVideo(name: String): MotionVideo? = runCatching {
        val o = JSONObject(File(dir, hash("artist|$name") + ".json").readText()).optJSONObject("v") ?: return@runCatching null
        o.optString("url").takeIf { it.isNotEmpty() }?.let { MotionVideo(it, o.optDouble("aspect", 1.0).toFloat(), o.optString("preview").takeIf { p -> p.isNotEmpty() }) }
    }.getOrNull()

    /** The artist's Apple id, official photo and moving portrait (rare: most artists have none). */
    suspend fun artist(name: String): AppleArtist? = cached("artist|$name", LONG) {
        val id = findArtistId(name) ?: return@cached JSONObject()
        val attrs = apiFirst("artists/$id?extend=editorialVideo")?.optJSONObject("attributes")
        val video = attrs?.optJSONObject("editorialVideo")?.let { pickVideo(it, ARTIST_KEYS) }
        val photo = attrs?.optJSONObject("artwork")?.optString("url")?.takeIf { it.isNotEmpty() }?.let { artwork(it, 1200) }
        JSONObject().put("id", id).put("photo", photo.orEmpty())
            .apply { video?.let { put("url", it.url).put("aspect", it.aspect.toDouble()).put("preview", it.preview.orEmpty()) } }
    }?.let { o ->
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return@let null
        AppleArtist(
            id, o.optString("photo").takeIf { it.isNotEmpty() },
            o.optString("url").takeIf { it.isNotEmpty() }?.let { MotionVideo(it, o.optDouble("aspect", 1.0).toFloat(), o.optString("preview").takeIf { p -> p.isNotEmpty() }) },
        )
    }

    /** The artist's most played songs on Apple Music ("Classement des morceaux"), names in rank order. */
    suspend fun topSongs(name: String): List<String> {
        val id = artist(name)?.id ?: return emptyList()
        val o = cached("top|$id", WEEK) {
            val view = apiFirst("artists/$id?views=top-songs&limit[top-songs]=30")
                ?.optJSONObject("views")?.optJSONObject("top-songs")?.optJSONArray("data")
            JSONObject().put("names", JSONArray((0 until (view?.length() ?: 0)).mapNotNull {
                view!!.optJSONObject(it)?.optJSONObject("attributes")?.optString("name")?.takeIf { n -> n.isNotEmpty() }
            }))
        } ?: return emptyList()
        val arr = o.optJSONArray("names") ?: return emptyList()
        return (0 until arr.length()).map { arr.getString(it) }
    }

    /** The artist's photo already saved on the phone, without waiting; null when unknown yet. */
    fun peekArtistPhoto(name: String): String? = runCatching {
        val o = JSONObject(File(dir, hash("artist|$name") + ".json").readText())
        o.optJSONObject("v")?.optString("photo")?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    // ---- Concerts ---------------------------------------------------------------------------

    /** Upcoming concerts of the artist, soonest first. Empty when there are none or the page could not be read. */
    suspend fun concerts(artistId: String): List<Concert> {
        if (!artistId.all { it.isDigit() }) return emptyList()
        val o = cached("concerts|$artistId", SHORT) {
            val html = get("https://music.apple.com/$local/concerts/artist/$artistId", "text/html") ?: throw IOException("concerts")
            JSONObject().put("items", JSONArray(parseConcerts(html).map { c ->
                JSONObject().put("id", c.id).put("city", c.city).put("venue", c.venue)
                    .put("start", c.startMs).put("tz", c.timeZone).put("url", c.url)
            }))
        } ?: return emptyList()
        val items = o.optJSONArray("items") ?: return emptyList()
        val now = System.currentTimeMillis()
        return (0 until items.length()).map { items.getJSONObject(it) }.map {
            Concert(it.optString("id"), it.optString("city"), it.optString("venue"), it.optLong("start"), it.optString("tz"), it.optString("url"))
        }.filter { it.startMs > now - 6 * HOUR }
    }

    // ---- Lyrics -----------------------------------------------------------------------------

    /** Apple's lyrics for a song as LRC (word timings when Apple has them), or null. */
    suspend fun lyrics(title: String, artist: String, durationMs: Long, isrc: String = ""): String? =
        lyricsFull(title, artist, durationMs, isrc)?.lrc

    /** Apple's lyrics with the translations Apple ships with them, if any. */
    suspend fun lyricsFull(title: String, artist: String, durationMs: Long, isrc: String = ""): AppleLyricsResult? = withContext(Dispatchers.IO) {
        // The same recording is often listed several times (single, album, deluxe), and Apple has
        // lyrics on some of them only: the three best matches are tried in turn.
        val ids = runCatching { findTracks(AppleQuery("", "", artist, title, durationMs, isrc)).map { it.first.id } }.getOrDefault(emptyList())
        for (id in ids.distinct().take(3)) lyricsFullById(id)?.let { return@withContext it }
        null
    }

    /** Lyrics of an Apple song id, through Paxsenix then Zarz. */
    suspend fun lyricsById(id: String): String? = lyricsFullById(id)?.lrc

    private suspend fun lyricsFullById(id: String): AppleLyricsResult? = withContext(Dispatchers.IO) {
        for (url in listOf("https://lyrics.paxsenix.org/apple-music/lyrics?id=$id", "https://api.zarz.moe/apple-music/lyrics?id=$id&v=1")) {
            val raw = get(url, "application/json", timeout = 30_000)?.trim() ?: continue
            val lrc = AppleLyrics.toLrc(raw) ?: continue
            return@withContext AppleLyricsResult(lrc, AppleLyrics.translations(raw))
        }
        null
    }

    // ---- Matching for "Compléter les infos" ---------------------------------------------------

    /** The Apple song for a local song, with how sure the match is. Throws [IOException] when Apple cannot be reached. */
    suspend fun findTrack(q: AppleQuery): Pair<AppleTrack, Confidence>? = findTracks(q).firstOrNull()

    /** Every Apple song that fits the local song, best first (by ISRC, else by title, artist and length). */
    suspend fun findTracks(q: AppleQuery): List<Pair<AppleTrack, Confidence>> = withContext(Dispatchers.IO) {
        if (q.isrc.isNotBlank()) {
            val songs = api("us", "songs?filter[isrc]=${enc(q.isrc.trim().uppercase(Locale.ROOT))}")?.optJSONArray("data")
            val tracks = songs?.let { (0 until it.length()).mapNotNull { i -> parseTrack(it.optJSONObject(i)) } }.orEmpty()
            // One recording can be on several releases: the one named like the local album comes first.
            val sorted = tracks.sortedByDescending { q.album.isNotBlank() && Match.albumNameClose(it.albumName, q.album) }
            if (sorted.isNotEmpty()) return@withContext sorted.map { it to Confidence.EXACT }
        }
        val term = "${Match.clean(q.title)} ${Match.firstArtist(q.artist)}".trim()
        if (term.isBlank()) return@withContext emptyList()
        for (sf in storefronts) {
            val items = api(sf, "search?term=${enc(term)}&types=songs&limit=20")?.optJSONObject("results")?.optJSONObject("songs")?.optJSONArray("data") ?: continue
            val tracks = (0 until items.length()).mapNotNull { parseTrack(items.optJSONObject(it)) }
            Match.rankTracks(tracks, q).takeIf { it.isNotEmpty() }?.let { return@withContext it }
        }
        emptyList()
    }

    /** Candidate songs for a search the user typed or for the local song, best first. */
    suspend fun searchTracks(term: String, q: AppleQuery): List<Pair<AppleTrack, Confidence>> = withContext(Dispatchers.IO) {
        val items = api(storefronts.first(), "search?term=${enc(term)}&types=songs&limit=25")
            ?.optJSONObject("results")?.optJSONObject("songs")?.optJSONArray("data") ?: return@withContext emptyList()
        val tracks = (0 until items.length()).mapNotNull { parseTrack(items.optJSONObject(it)) }
        val ranked = Match.rankTracks(tracks, q)
        ranked + tracks.filter { t -> ranked.none { it.first.id == t.id } }.map { it to Confidence.DOUBTFUL }
    }

    /** The Apple album for a local album, with how sure the match is. Throws [IOException] when Apple cannot be reached. */
    suspend fun findAlbum(q: AppleQuery): Pair<String, Confidence>? = withContext(Dispatchers.IO) {
        findAlbumMatch(q)
    }

    /** Candidate albums for a search, best first. */
    suspend fun searchAlbums(term: String, q: AppleQuery): List<Pair<AppleAlbum, Confidence>> = withContext(Dispatchers.IO) {
        val items = api(storefronts.first(), "search?term=${enc(term)}&types=albums&limit=25")
            ?.optJSONObject("results")?.optJSONObject("albums")?.optJSONArray("data") ?: return@withContext emptyList()
        (0 until items.length()).mapNotNull { parseAlbum(items.optJSONObject(it)) }.map { a ->
            a to when {
                Match.key(a.name) == Match.key(q.album) && Match.anyArtist(a.artist, q) -> Confidence.LIKELY
                else -> Confidence.DOUBTFUL
            }
        }.sortedBy { it.second }
    }

    /** The album with all its songs, or null. Throws [IOException] when Apple cannot be reached. */
    suspend fun album(id: String): AppleAlbum? = withContext(Dispatchers.IO) {
        for (sf in storefronts) {
            val o = api(sf, "albums/$id?include=tracks")?.optJSONArray("data")?.optJSONObject(0) ?: continue
            val album = parseAlbum(o) ?: continue
            val rel = o.optJSONObject("relationships")?.optJSONObject("tracks")?.optJSONArray("data")
            val tracks = rel?.let { (0 until it.length()).mapNotNull { i -> parseTrack(it.optJSONObject(i), albumId = id) } }.orEmpty()
            return@withContext album.copy(tracks = tracks)
        }
        null
    }

    // ---- Catalogue search -------------------------------------------------------------------

    private suspend fun findAlbumId(q: AppleQuery): String? = findAlbumMatch(q)?.first

    /** The best match for the local album (used to fill tags). */
    private suspend fun findAlbumMatch(q: AppleQuery): Pair<String, Confidence>? = findAlbumCandidates(q, all = false).firstOrNull()

    /**
     * Apple albums that may be the local one, best first: by UPC, then the albums holding the song's
     * ISRC, then by names, then the song's own album. With [all] false, the first answer is enough.
     */
    private suspend fun findAlbumCandidates(q: AppleQuery, all: Boolean = true): List<Pair<String, Confidence>> {
        val out = LinkedHashMap<String, Confidence>()
        fun add(id: String?, c: Confidence) { if (!id.isNullOrEmpty() && id !in out) out[id] = c }
        val upc = q.upc.trim().trimStart('0')
        if (upc.isNotEmpty() && upc.all { it.isDigit() }) {
            val items = api("us", "albums?filter[upc]=${enc(q.upc.trim())}")?.optJSONArray("data")
            if (items != null) for (i in 0 until items.length()) {
                val o = items.optJSONObject(i) ?: continue
                val u = o.optJSONObject("attributes")?.optString("upc")?.trimStart('0').orEmpty()
                if (u == upc || u.isEmpty()) add(o.optString("id"), Confidence.EXACT)
            }
            if (!all && out.isNotEmpty()) return out.toList()
        }
        if (q.isrc.isNotBlank()) {
            val songs = api("us", "songs?filter[isrc]=${enc(q.isrc.trim().uppercase(Locale.ROOT))}&include=albums")?.optJSONArray("data")
            if (songs != null) {
                val albums = (0 until songs.length()).mapNotNull { i ->
                    songs.optJSONObject(i)?.optJSONObject("relationships")?.optJSONObject("albums")?.optJSONArray("data")?.optJSONObject(0)
                }
                // The edition named like the local album first, then the others holding the same recording.
                albums.sortedByDescending { Match.albumScore(it.optJSONObject("attributes")?.optString("name").orEmpty(), q.album) }
                    .forEach { add(it.optString("id"), Confidence.EXACT) }
            }
            if (!all && out.isNotEmpty()) return out.toList()
        }
        val term = Match.searchTerm(q)
        if (q.album.isNotBlank()) for (sf in storefronts) {
            val items = api(sf, "search?term=${enc(term)}&types=albums&limit=20")
                ?.optJSONObject("results")?.optJSONObject("albums")?.optJSONArray("data") ?: continue
            val ranked = Match.rankAlbums(items, q)
            ranked.forEach { add(it, Confidence.LIKELY) }
            if (ranked.isNotEmpty()) break
        }
        if (!all && out.isNotEmpty()) return out.toList()
        // Last resort: the song's own album, found from the song (Mornye does the same from a track).
        if (q.title.isNotBlank() && (all || out.isEmpty())) {
            val track = runCatching { findTrack(q.copy(isrc = ""))?.first }.getOrNull()
            // Only when the local album is that release, or a single named after the song.
            val fits = track != null && (Match.albumNameClose(track.albumName, q.album) || Match.key(q.album) == Match.key(q.title))
            if (fits) add(track!!.albumId, Confidence.LIKELY)
        }
        return out.toList()
    }

    private suspend fun findArtistId(name: String): String? {
        if (name.isBlank()) return null
        for (sf in storefronts) {
            val items = api(sf, "search?term=${enc(name)}&types=artists&limit=10")
                ?.optJSONObject("results")?.optJSONObject("artists")?.optJSONArray("data") ?: continue
            Match.bestArtist(items, name)?.let { return it }
        }
        return null
    }

    private fun parseTrack(o: JSONObject?, albumId: String? = null): AppleTrack? {
        val a = o?.optJSONObject("attributes") ?: return null
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return null
        val album = albumId ?: o.optJSONObject("relationships")?.optJSONObject("albums")?.optJSONArray("data")?.optJSONObject(0)?.optString("id")
            ?: Regex("""/album/[^/]+/(\d+)""").find(a.optString("url"))?.groupValues?.get(1).orEmpty()
        return AppleTrack(
            id, a.optString("name"), a.optString("artistName"), a.optString("albumName"),
            a.optString("albumArtistName").ifEmpty { a.optString("artistName") },
            a.optInt("trackNumber"), a.optInt("discNumber"), a.optLong("durationInMillis"), a.optString("isrc"),
            a.optString("composerName"), a.optJSONArray("genreNames")?.optString(0).orEmpty(), a.optString("releaseDate"),
            a.optString("contentRating") == "explicit", album,
            a.optJSONObject("artwork")?.optString("url").orEmpty(),
        )
    }

    private fun parseAlbum(o: JSONObject?): AppleAlbum? {
        val a = o?.optJSONObject("attributes") ?: return null
        val id = o.optString("id").takeIf { it.isNotEmpty() } ?: return null
        return AppleAlbum(
            id, a.optString("name"), a.optString("artistName"), a.optString("releaseDate"),
            a.optJSONArray("genreNames")?.optString(0).orEmpty(), a.optString("recordLabel"), a.optString("copyright"),
            a.optString("upc"), a.optInt("trackCount"), a.optBoolean("isCompilation"),
            a.optJSONObject("artwork")?.optString("url").orEmpty(),
        )
    }

    // ---- Network ----------------------------------------------------------------------------

    /** First item of a catalogue answer, trying each storefront until one has it. */
    private suspend fun apiFirst(path: String): JSONObject? {
        for (sf in storefronts) api(sf, path)?.optJSONArray("data")?.optJSONObject(0)?.let { return it }
        return null
    }

    /**
     * A catalogue call with the web token; a refused token is fetched again once. Null means Apple
     * answered "not here" (404); any failure to get an answer throws [IOException].
     */
    private suspend fun api(sf: String, path: String): JSONObject? = withContext(Dispatchers.IO) {
        val url = "https://amp-api.music.apple.com/v1/catalog/$sf/$path" + (if ('?' in path) "&" else "?") + "l=en-US"
        // As Mornye's extension: a refused token is fetched again once; a busy server (429, 5xx), a
        // timeout or a dropped connection is retried with a growing wait, Apple's Retry-After included.
        var refreshed = false
        var attempt = 0
        var last: IOException? = null
        while (attempt < MAX_ATTEMPTS) {
            val t = token(refresh = false) ?: throw IOException("token")
            val conn = open(url, "application/json", 15_000).apply {
                setRequestProperty("Authorization", "Bearer $t")
                setRequestProperty("Origin", "https://music.apple.com")
                setRequestProperty("Referer", "https://music.apple.com/")
            }
            var wait = 0L
            try {
                val code = conn.responseCode
                when (code) {
                    200 -> return@withContext JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    404 -> return@withContext null
                    401, 403 -> {
                        if (refreshed) throw IOException("unauthorized")
                        refreshed = true
                        attempt = 0
                        token(refresh = true) ?: throw IOException("token")
                        continue
                    }
                    408, 425, 429, in 500..599 -> {
                        last = IOException("HTTP $code")
                        wait = retryAfter(conn.getHeaderField("Retry-After"))
                    }
                    else -> throw IOException("HTTP $code")
                }
            } catch (e: java.net.SocketTimeoutException) {
                last = e
            } catch (e: java.net.ConnectException) {
                last = e
            } catch (e: java.net.UnknownHostException) {
                throw e
            } catch (e: IOException) {
                if (e.message?.startsWith("HTTP") == true || e.message == "unauthorized" || e.message == "token") throw e
                last = e
            } catch (e: Exception) {
                throw IOException(e)
            } finally {
                conn.disconnect()
            }
            attempt++
            if (attempt >= MAX_ATTEMPTS) break
            val backoff = minOf(250L shl (attempt - 1), 4_000L)
            kotlinx.coroutines.delay(maxOf(backoff, wait) + (0..backoff / 4).random())
        }
        throw last ?: IOException("unanswered")
    }

    /** Apple's Retry-After (seconds or a date), at most 30 s. */
    private fun retryAfter(raw: String?): Long {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return 0
        v.toDoubleOrNull()?.let { return minOf((it * 1000).toLong(), 30_000L) }
        return runCatching { minOf(maxOf(java.time.ZonedDateTime.parse(v, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - System.currentTimeMillis(), 0), 30_000L) }.getOrDefault(0)
    }

    private suspend fun token(refresh: Boolean): String? = tokenLock.withLock {
        if (!refresh && token != null && System.currentTimeMillis() < tokenExpiry) return@withLock token
        val saved = File(dir, "token")
        if (!refresh && token == null) {
            runCatching { saved.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { t ->
                val exp = expiry(t)
                if (System.currentTimeMillis() < exp) { token = t; tokenExpiry = exp; return@withLock t }
            }
        }
        val html = get("https://music.apple.com/us/browse", "text/html") ?: get("https://music.apple.com/us/browse", "text/html") ?: return@withLock null
        var found = Regex("""devToken=([A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+)""").find(html)?.groupValues?.get(1)
            ?: JWT.find(html)?.value
        if (found == null) {
            val scripts = Regex("""src="(/assets/index[^"]*\.js)"""").findAll(html).map { it.groupValues[1] }
                .filterNot { "legacy" in it }.take(4).toList()
            for (src in scripts) {
                // The script is several MB: a slow mobile network gets time, and a second try.
                found = (get("https://music.apple.com$src", "*/*", timeout = 90_000) ?: get("https://music.apple.com$src", "*/*", timeout = 90_000))
                    ?.let { JWT.find(it)?.value }
                if (found != null) break
            }
        }
        found?.also {
            token = it
            tokenExpiry = expiry(it)
            runCatching { saved.writeText(it) }
        }
    }

    /** The token's own expiry, five minutes early; twelve hours when it cannot be read. */
    private fun expiry(jwt: String): Long = runCatching {
        val payload = String(Base64.decode(jwt.split('.')[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP))
        JSONObject(payload).getLong("exp") * 1000 - 5 * 60_000
    }.getOrElse { System.currentTimeMillis() + 12 * HOUR }

    private fun open(url: String, accept: String, timeout: Int): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = timeout
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", BROWSER)
            setRequestProperty("Accept", accept)
            setRequestProperty("Accept-Language", "en-US,en;q=0.8")
        }

    /** A plain GET; null on any failure or non-200 answer. */
    private fun get(url: String, accept: String, timeout: Int = 20_000): String? {
        val conn = runCatching { open(url, accept, timeout) }.getOrNull() ?: return null
        return try {
            if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
        } catch (e: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    // ---- Cache ------------------------------------------------------------------------------

    /**
     * The answer saved for [key] while it is fresh, else [load]'s. An empty object is a real "not
     * found" (kept a week). A [load] that throws (no network, token refused) saves nothing and
     * returns null, so the next visit tries again.
     */
    /**
     * "Compléter les infos": the album the user confirmed is the one whose animated cover is shown,
     * saved under each name the local album may carry (before and after its tags are rewritten).
     */
    /** The animated cover of one Apple album (null: none, or Apple did not answer). */
    suspend fun albumVideoById(appleId: String): MotionVideo? = withContext(Dispatchers.IO) {
        runCatching {
            apiFirst("albums/$appleId?extend=editorialVideo")?.optJSONObject("attributes")?.optJSONObject("editorialVideo")?.let { pickVideo(it, ALBUM_KEYS) }
        }.getOrNull()
    }

    suspend fun pinAlbumVideo(appleId: String, names: List<Pair<String, String>>): MotionVideo? = withContext(Dispatchers.IO) {
        val video = albumVideoById(appleId)
        val v = JSONObject().put("id", appleId).apply { video?.let { put("url", it.url).put("aspect", it.aspect.toDouble()).put("preview", it.preview.orEmpty()) } }
        for ((album, artist) in names.distinct()) {
            if (album.isBlank()) continue
            runCatching { File(dir, hash("album|$album|$artist") + ".json").writeText(JSONObject().put("at", System.currentTimeMillis()).put("v", v).toString()) }
        }
        video
    }

    /** When each album lookup was last written to the journal: once a minute is enough. */
    private val seen = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private suspend fun cached(key: String, ttl: Long, load: suspend () -> JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        val file = File(dir, hash(key) + ".json")
        runCatching { JSONObject(file.readText()) }.getOrNull()?.let { o ->
            val value = o.optJSONObject("v") ?: JSONObject()
            val life = if (value.length() == 0 || !value.has("url") && key.startsWith("album|")) minOf(ttl, WEEK) else ttl
            if (System.currentTimeMillis() - o.optLong("at") < life) {
                if (key.startsWith("album|") && System.currentTimeMillis() - (seen.put(key, System.currentTimeMillis()) ?: 0L) > 60_000) com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "« ${key.split('|').getOrNull(1)} » : déjà connu → " + if (value.has("url")) "animée" else "aucune animation")
                return@withContext value
            }
        }
        val value = try { load() } catch (e: Exception) {
            return@withContext null
        }
        runCatching { file.writeText(JSONObject().put("at", System.currentTimeMillis()).put("v", value).toString()) }
        value
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(Match.key(s).toByteArray()).joinToString("") { "%02x".format(it) }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        private const val HOUR = 3_600_000L
        private const val WEEK = 7 * 24 * HOUR
        private const val MAX_ATTEMPTS = 4
        private const val LONG = 30 * 24 * HOUR
        private const val SHORT = 12 * HOUR
        private val JWT = Regex("""eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
        private const val BROWSER = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

        // Same priority as Mornye's extension: the tall album cover first, then square, then wide.
        val ALBUM_KEYS = listOf("motionDetailTall", "motionTallVideo3x4", "motionArtworkTall3x4", "motionDetailSquare", "motionSquareVideo1x1", "motionArtworkSquare1x1")
        val ARTIST_KEYS = listOf("motionArtistSquare1x1", "motionArtistFullscreen16x9", "motionArtistWide16x9", "motionArtworkWide16x9", "motionDetailWide", "motionDetailSquare", "motionSquareVideo1x1")

        /** An Apple artwork template ({w}x{h}) at [size] pixels. */
        fun artwork(template: String, size: Int): String =
            template.replace("{w}", size.toString()).replace("{h}", size.toString()).replace("{f}", "jpg").replace("{c}", "bb")

        /** The first key with a video, and its shape from the preview frame (or from the key's name). */
        fun pickVideo(editorial: JSONObject, keys: List<String>): MotionVideo? {
            for (k in keys) {
                val entry = editorial.optJSONObject(k) ?: continue
                val url = entry.optString("video").takeIf { it.startsWith("https://") } ?: continue
                val frame = entry.optJSONObject("previewFrame")
                val w = frame?.optDouble("width", 0.0) ?: 0.0
                val h = frame?.optDouble("height", 0.0) ?: 0.0
                val aspect = when {
                    w > 0 && h > 0 -> (w / h).toFloat()
                    "Tall" in k || "3x4" in k -> 0.75f
                    "Wide" in k || "16x9" in k || "Fullscreen" in k -> 16f / 9f
                    else -> 1f
                }
                val preview = frame?.optString("url")?.takeIf { it.isNotEmpty() }?.let { t ->
                    val w2 = 1080
                    val h2 = if (aspect > 0f) (w2 / aspect).toInt() else w2
                    t.replace("{w}", w2.toString()).replace("{h}", h2.toString()).replace("{f}", "jpg").replace("{c}", "bb")
                }
                return MotionVideo(url, aspect, preview)
            }
            return null
        }

        /** Concerts from the JSON that music.apple.com puts in its concerts page, soonest first. */
        fun parseConcerts(html: String): List<Concert> {
            val json = Regex("""<script\b[^>]*\bid=["']serialized-server-data["'][^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1) ?: return emptyList()
            val root = runCatching { JSONArray(json) }.getOrNull()
                ?: runCatching { JSONObject(json).optJSONArray("data") }.getOrNull() ?: return emptyList()
            val out = LinkedHashMap<String, Concert>()
            for (p in 0 until minOf(root.length(), 5)) {
                val sections = root.optJSONObject(p)?.optJSONObject("data")?.optJSONArray("sections") ?: continue
                for (s in 0 until minOf(sections.length(), 30)) {
                    val section = sections.optJSONObject(s) ?: continue
                    if (section.optString("itemKind") != "calendarEventLockup") continue
                    val items = section.optJSONArray("items") ?: continue
                    for (i in 0 until minOf(items.length(), 500)) {
                        val item = items.optJSONObject(i) ?: continue
                        if (item.optBoolean("isDisabled")) continue
                        val d = item.optJSONObject("contentDescriptor") ?: continue
                        if (d.optString("kind") != "concert") continue
                        val id = d.optJSONObject("identifiers")?.optString("storeAdamID").orEmpty()
                        val date = item.optJSONObject("artwork")?.optString("date").orEmpty()
                        val start = runCatching { java.time.Instant.parse(date).toEpochMilli() }.getOrNull() ?: continue
                        val city = item.optString("title").trim()
                        if (id.isEmpty() || city.isEmpty() || id in out) continue
                        val url = d.optString("url").takeIf { Regex("""^https://music\.apple\.com/[a-z]{2}/concerts/ce\.[a-z0-9-]+$""", RegexOption.IGNORE_CASE).matches(it) }.orEmpty()
                        out[id] = Concert(
                            id, city, item.optString("subtitle").split('·').firstOrNull()?.trim().orEmpty(),
                            start, item.optJSONObject("artwork")?.optString("timeZone").orEmpty(), url,
                        )
                    }
                }
            }
            return out.values.sortedBy { it.startMs }
        }
    }
}

/** Name matching between the user's tags and Apple's catalogue. */
internal object Match {
    /** Lower case, no accents, no punctuation, no "(feat. …)" or edition suffixes. */
    fun key(s: String): String {
        val n = Normalizer.normalize(clean(s).lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return n.replace("&", " and ").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }

    /** Drops what tags add and Apple names differently: features, editions, "- Single". */
    fun clean(s: String): String = s
        .replace(Regex("""\s*[(\[](feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+(feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*[(\[]\s*from\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*[(\[][^)\]]*(edition|version|deluxe|remaster(ed)?|explicit|clean|bonus|expanded|anniversary)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s*:\s+[^:]*(edition|version|deluxe|remaster(ed)?|expanded)\s*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+-\s+(single|ep)$""", RegexOption.IGNORE_CASE), "")
        .trim()

    /** "Various Artists" and its usual spellings. */
    fun isVarious(s: String) = key(s) in setOf("various artists", "various", "va", "artistes divers", "artistes varies", "compilation")

    fun firstArtist(s: String): String = s.split(Regex("""\s*(,|;|/|&| feat\.? | ft\.? | featuring | x | et | and )\s*""", RegexOption.IGNORE_CASE)).first().trim()

    private fun sameArtist(a: String, b: String): Boolean {
        val x = key(a); val y = key(b)
        if (x.isEmpty() || y.isEmpty()) return false
        val fa = key(firstArtist(a)); val fb = key(firstArtist(b))
        return x == y || fa == fb || (fb.length >= 3 && x.contains(fb)) || (fa.length >= 3 && y.contains(fa))
    }

    /** Apple's artist matches the local album artist or the song's artist. */
    fun anyArtist(apple: String, q: AppleQuery): Boolean =
        sameArtist(apple, q.albumArtist) || sameArtist(apple, q.artist) || (isVarious(q.albumArtist) && isVarious(apple))

    fun albumNameClose(apple: String, local: String): Boolean = key(local).isEmpty() || albumScore(apple, local) >= 2

    /**
     * An album name without what soundtracks and presented records add around the title:
     * "Metro Boomin Presents Spider-Man: Across the Spider-Verse (Soundtrack From and Inspired by the
     * Motion Picture)" and "Spider-Man: Across the Spider-Verse" are the same album.
     */
    fun albumKey(s: String): String = key(s)
        .replace(Regex("""^.{1,40}? presents """), "")
        .replace(Regex("""\s*\b(music from( and inspired by)?|songs from|(the )?original( motion picture| television| broadway| game)?( cast)?( soundtrack| score| recording)|(motion picture )?soundtrack|ost)\b.*$"""), "")
        .trim()

    /** 3 same name, 2 one contains the other, 1 mostly the same words, 0 different. */
    fun albumScore(apple: String, local: String): Int {
        val a = albumKey(apple).ifEmpty { key(apple) }
        val l = albumKey(local).ifEmpty { key(local) }
        if (a.isEmpty() || l.isEmpty()) return 0
        if (a == l || key(apple) == key(local)) return 3
        if (a.startsWith(l) || l.startsWith(a) || (l.length >= 8 && a.contains(l)) || (a.length >= 8 && l.contains(a))) return 2
        val wa = a.split(' ').toSet(); val wl = l.split(' ').toSet()
        val common = wa.intersect(wl).size.toFloat() / wa.union(wl).size
        return if (common >= 0.6f) 1 else 0
    }

    /** A short search: the album's own title (no soundtrack wording), then its first artist. */
    fun searchTerm(q: AppleQuery): String {
        // Kept as written (accents, capitals): only the soundtrack wording and "X Presents" go.
        val trimmed = clean(q.album)
            .replace(Regex("""^.{1,40}?\s+presents\s*:?\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[(\[]?\s*\b(music from|songs from|original (motion picture |television |broadway )?(cast )?(soundtrack|score|recording)|(motion picture )?soundtrack)\b.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[^\p{L}\p{N}']+"""), " ").trim()
        val title = trimmed.ifEmpty { clean(q.album) }.split(' ').filter { it.isNotEmpty() }.take(8).joinToString(" ")
        val artist = firstArtist(q.albumArtist.ifBlank { q.artist }.let { if (isVarious(it)) "" else it })
        return "$title $artist".trim()
    }

    /** Matching Apple albums, best first (same name, then close names). */
    fun rankAlbums(items: JSONArray, q: AppleQuery): List<String> {
        val scored = ArrayList<Pair<String, Int>>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val a = o.optJSONObject("attributes") ?: continue
            val score = albumScore(a.optString("name"), q.album)
            if (score == 0) continue
            val various = isVarious(q.albumArtist) || a.optBoolean("isCompilation")
            if (!anyArtist(a.optString("artistName"), q) && !(various && score >= 2)) continue
            scored += o.optString("id") to score
        }
        return scored.sortedByDescending { it.second }.map { it.first }
    }

    fun bestAlbum(items: JSONArray, q: AppleQuery): String? = rankAlbums(items, q).firstOrNull()

    fun bestArtist(items: JSONArray, name: String): String? {
        val want = key(name)
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            if (key(o.optJSONObject("attributes")?.optString("name").orEmpty()) == want) return o.optString("id")
        }
        return null
    }

    /** Songs that fit [q], best first: same title and artist, length within 4 s when it is known. */
    fun rankTracks(tracks: List<AppleTrack>, q: AppleQuery): List<Pair<AppleTrack, Confidence>> {
        val want = key(q.title)
        return tracks.mapNotNull { t ->
            if (!sameArtist(t.artist, q.artist) && !sameArtist(t.albumArtist, q.albumArtist.ifBlank { q.artist })) return@mapNotNull null
            val name = key(t.name)
            if (name != want && !name.startsWith(want) && !want.startsWith(name)) return@mapNotNull null
            val gap = if (q.durationMs > 0) kotlin.math.abs(t.durationMs - q.durationMs) else 0
            if (q.durationMs > 0 && gap > 4000) return@mapNotNull null
            val sameAlbum = q.album.isNotBlank() && key(t.albumName) == key(q.album)
            val score = gap + (if (name == want) 0 else 2000) + (if (sameAlbum) 0 else 1500)
            Triple(t, score, if (name == want && gap <= 2000) Confidence.LIKELY else Confidence.DOUBTFUL)
        }.sortedBy { it.second }.map { it.first to it.third }
    }

    // 1.10.0 helpers kept for its tests.
    fun bestAlbum(items: JSONArray, album: String, artist: String): String? = bestAlbum(items, AppleQuery(album, artist, artist))
    fun bestSong(items: JSONArray, title: String, artist: String, durationMs: Long): String? {
        val tracks = (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val a = o.optJSONObject("attributes") ?: return@mapNotNull null
            AppleTrack(o.optString("id"), a.optString("name"), a.optString("artistName"), a.optString("albumName"), a.optString("artistName"),
                0, 0, a.optLong("durationInMillis"), "", "", "", "", false, "")
        }
        return rankTracks(tracks, AppleQuery("", "", artist, title, durationMs)).firstOrNull()?.first?.id
    }
}

/** Apple lyrics as LRC, and Apple's translations: language → (line start in ms → translated line). */
data class AppleLyricsResult(val lrc: String, val translations: Map<String, Map<Long, String>>)

/** Turns the relays' Apple lyrics JSON into LRC, with word timings (enhanced LRC) when present. */
internal object AppleLyrics {
    private val lineTag = Regex("""<p\b([^>]*)>""")
    private val beginAttr = Regex("""\bbegin="([^"]+)"""")
    private val keyAttr = Regex("""\bitunes:key="([^"]+)"""")
    private val translationTag = Regex("""<translation\b([^>]*)>(.*?)</translation>""", RegexOption.DOT_MATCHES_ALL)
    private val langAttr = Regex("""\bxml:lang="([^"]+)"""")
    private val textTag = Regex("""<text\b[^>]*\bfor="([^"]+)"[^>]*>(.*?)</text>""", RegexOption.DOT_MATCHES_ALL)

    /**
     * Apple's own translations, read from the TTML: each `<text for="L12">` is matched to the line
     * with that key, and keyed by that line's start time (the LRC keeps no line keys).
     */
    fun translations(raw: String): Map<String, Map<Long, String>> {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val ttml = (field(o, "ttmlContent") as? String)?.takeIf { it.contains("<translation") } ?: return emptyMap()
        val starts = HashMap<String, Long>()
        for (m in lineTag.findAll(ttml)) {
            val attrs = m.groupValues[1]
            val key = keyAttr.find(attrs)?.groupValues?.get(1) ?: continue
            val begin = beginAttr.find(attrs)?.groupValues?.get(1)?.let { ttmlTime(it) } ?: continue
            starts.putIfAbsent(key, begin)
        }
        val out = LinkedHashMap<String, Map<Long, String>>()
        for (t in translationTag.findAll(ttml)) {
            val lang = langAttr.find(t.groupValues[1])?.groupValues?.get(1)?.substringBefore('-')?.lowercase(Locale.ROOT) ?: continue
            val lines = LinkedHashMap<Long, String>()
            for (x in textTag.findAll(t.groupValues[2])) {
                val at = starts[x.groupValues[1]] ?: continue
                val text = unescape(x.groupValues[2].replace(Regex("<[^>]+>"), "")).trim()
                if (text.isNotEmpty()) lines[at] = text
            }
            if (lines.isNotEmpty()) out[lang] = lines
        }
        return out
    }

    /** "14.983", "1:02.345" or "1:02:03.4" in ms. */
    fun ttmlTime(s: String): Long? {
        val parts = s.trim().removeSuffix("s").split(':')
        var total = 0.0
        for (p in parts) total = total * 60 + (p.toDoubleOrNull() ?: return null)
        return (total * 1000).toLong()
    }

    private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&")

    fun toLrc(raw: String): String? {
        if (raw.isEmpty() || raw.startsWith("<")) return null
        if (raw.startsWith("\"")) return runCatching { JSONArray("[$raw]").getString(0).trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        val o = runCatching { JSONObject(raw) }.getOrNull()
        val lines = o?.let { field(it, "content") as? JSONArray } ?: runCatching { JSONArray(raw) }.getOrNull()
        val kind = o?.let { (field(it, "type") as? String)?.lowercase(Locale.ROOT) }.orEmpty()
        if (lines != null && lines.length() > 0 && kind != "unsynced") fromContent(lines, words = kind != "line")?.let { return it }
        if (o != null) {
            (field(o, "elrc") as? String)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            (field(o, "lrc") as? String)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            (field(o, "plain") as? String)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        return null
    }

    private fun fromContent(lines: JSONArray, words: Boolean): String? {
        val sb = StringBuilder()
        for (i in 0 until lines.length()) {
            val line = lines.optJSONObject(i) ?: continue
            val parts = field(line, "text") as? JSONArray ?: continue
            val texts = (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }
            if (texts.none { (field(it, "text") as? String).orEmpty().isNotBlank() }) continue
            val start = (field(line, "timestamp") as? Number)?.toLong() ?: continue
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append('[').append(stamp(start)).append(']')
            for (p in texts) {
                val t = (field(p, "text") as? String).orEmpty()
                val at = (field(p, "timestamp") as? Number)?.toLong()
                if (words && at != null) sb.append('<').append(stamp(at)).append('>')
                sb.append(t)
                if (field(p, "part") != true) sb.append(' ')
            }
            while (sb.endsWith(" ")) sb.setLength(sb.length - 1)
        }
        return sb.toString().takeIf { it.isNotBlank() }
    }

    /** Keys are matched without regard to case ("oppositeTurn", "elrcMultiPerson"…). */
    private fun field(o: JSONObject, name: String): Any? {
        if (o.has(name)) return o.opt(name)
        val k = o.keys().asSequence().firstOrNull { it.equals(name, ignoreCase = true) } ?: return null
        return o.opt(k)
    }

    private fun stamp(ms: Long): String {
        val m = ms / 60_000
        val s = (ms % 60_000) / 1000
        val cs = (ms % 1000) / 10
        return "%02d:%02d.%02d".format(Locale.ROOT, m, s, cs)
    }
}

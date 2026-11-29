package com.rostomusic.app.data.apple

import com.rostomusic.app.domain.LrcParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Parsing of Apple's answers, on payloads shaped like the ones Mornye's own tests use. */
@RunWith(RobolectricTestRunner::class)
class AppleParsingTest {

    @Test
    fun syllableLyricsBecomeWordTimedLrc() {
        val raw = """{"type":"Syllable","content":[
            {"timestamp":1000,"text":[{"text":"Hel","part":true,"timestamp":1000},{"text":"lo","part":false,"timestamp":1300},{"text":"world","part":false,"timestamp":1800}]},
            {"timestamp":65430,"text":[{"text":"Again","part":false,"timestamp":65430}]}
        ]}"""
        val lrc = AppleLyrics.toLrc(raw)!!
        assertEquals("[00:01.00]<00:01.00>Hel<00:01.30>lo <00:01.80>world\n[01:05.43]<01:05.43>Again", lrc)
        val parsed = LrcParser.parse(lrc)
        assertTrue(parsed.synced)
        assertEquals(2, parsed.lines.size)
        assertEquals(1000L, parsed.lines[0].timeMs)
        assertTrue(parsed.lines[0].words.isNotEmpty())
    }

    @Test
    fun lineLyricsHaveNoWordTags() {
        val raw = """{"type":"Line","content":[{"timestamp":2500,"text":[{"text":"One line","part":false,"timestamp":2500}]}]}"""
        assertEquals("[00:02.50]One line", AppleLyrics.toLrc(raw))
    }

    @Test
    fun elrcAndPlainAreFallbacks() {
        assertEquals("[00:01.00]<00:01.00>Hi", AppleLyrics.toLrc("""{"elrc":"[00:01.00]<00:01.00>Hi"}"""))
        assertEquals("Just text", AppleLyrics.toLrc("""{"type":"Unsynced","plain":"Just text"}"""))
        assertNull(AppleLyrics.toLrc("<html>error</html>"))
        assertNull(AppleLyrics.toLrc("""{"error":"not found"}"""))
    }

    @Test
    fun concertsComeFromThePageJsonSoonestFirst() {
        fun event(id: String, date: String, city: String) = JSONObject()
            .put("title", city)
            .put("subtitle", "Example Hall · Tue, Oct 6 · 9 PM")
            .put("artwork", JSONObject().put("date", date).put("timeZone", "Europe/Paris"))
            .put("contentDescriptor", JSONObject().put("kind", "concert")
                .put("identifiers", JSONObject().put("storeAdamID", id))
                .put("url", "https://music.apple.com/fr/concerts/$id"))
        val items = JSONArray().put(event("ce.2", "2027-03-02T19:00:00Z", "Lyon")).put(event("ce.1", "2027-01-10T20:00:00Z", "Paris"))
            .put(event("ce.1", "2027-01-10T20:00:00Z", "Paris"))
        val page = JSONArray().put(JSONObject().put("data", JSONObject().put("sections",
            JSONArray().put(JSONObject().put("itemKind", "calendarEventLockup").put("items", items)))))
        val html = """<html><script type="application/json" id="serialized-server-data">$page</script></html>"""
        val concerts = AppleMusic.parseConcerts(html)
        assertEquals(listOf("Paris", "Lyon"), concerts.map { it.city })
        assertEquals("Example Hall", concerts[0].venue)
        assertEquals("Europe/Paris", concerts[0].timeZone)
        assertEquals("https://music.apple.com/fr/concerts/ce.1", concerts[0].url)
    }

    @Test
    fun tallAlbumVideoWinsAndKeepsItsShape() {
        val editorial = JSONObject()
            .put("motionDetailSquare", JSONObject().put("video", "https://example.test/square.m3u8"))
            .put("motionDetailTall", JSONObject().put("video", "https://example.test/tall.m3u8")
                .put("previewFrame", JSONObject().put("width", 1080).put("height", 1440)))
        val v = AppleMusic.pickVideo(editorial, AppleMusic.ALBUM_KEYS)!!
        assertEquals("https://example.test/tall.m3u8", v.url)
        assertEquals(0.75f, v.aspect, 0.01f)
        val wide = AppleMusic.pickVideo(JSONObject().put("motionArtistWide16x9", JSONObject().put("video", "https://example.test/w.m3u8")), AppleMusic.ARTIST_KEYS)!!
        assertEquals(16f / 9f, wide.aspect, 0.01f)
    }

    @Test
    fun matchingIgnoresFeaturesEditionsAndAccents() {
        val albums = JSONArray()
            .put(JSONObject().put("id", "1").put("attributes", JSONObject().put("name", "Other").put("artistName", "La Fouine")))
            .put(JSONObject().put("id", "2").put("attributes", JSONObject().put("name", "Capitale du crime (Deluxe Edition)").put("artistName", "La Fouine")))
        assertEquals("2", Match.bestAlbum(albums, "Capitale du Crime", "La Fouine"))
        val songs = JSONArray()
            .put(JSONObject().put("id", "9").put("attributes", JSONObject().put("name", "Rostova").put("artistName", "Someone").put("durationInMillis", 180000)))
            .put(JSONObject().put("id", "7").put("attributes", JSONObject().put("name", "Rostova (feat. X)").put("artistName", "La Fouine & X").put("durationInMillis", 181500)))
        assertEquals("7", Match.bestSong(songs, "Rostova", "La Fouine", 180000))
        val artists = JSONArray().put(JSONObject().put("id", "5").put("attributes", JSONObject().put("name", "Beyoncé")))
        assertEquals("5", Match.bestArtist(artists, "Beyonce"))
    }

    @Test
    fun appleTranslationsFollowTheLineKeys() {
        val ttml = """<tt><head><metadata><iTunesMetadata><translations><translation type="subtitle" xml:lang="fr-FR">""" +
            """<text for="L1">Les choses s&apos;effondrent</text><text for="L2"><span>Et le temps</span></text></translation></translations></iTunesMetadata></metadata></head>""" +
            """<body><div><p begin="14.983" end="17.6" itunes:key="L1">THINGS FALL APART</p><p begin="1:02.500" itunes:key="L2">AND TIME</p></div></body></tt>"""
        val raw = JSONObject().put("ttmlContent", ttml).toString()
        val t = AppleLyrics.translations(raw)
        assertEquals(setOf("fr"), t.keys)
        assertEquals("Les choses s'effondrent", t["fr"]!![14983L])
        assertEquals("Et le temps", t["fr"]!![62500L])
        assertEquals(emptyMap<String, Map<Long, String>>(), AppleLyrics.translations(JSONObject().put("ttmlContent", "<tt><translations/></tt>").toString()))
    }

    @Test
    fun soundtrackAndPresentedAlbumsMatch() {
        val apple = "METRO BOOMIN PRESENTS SPIDER-MAN: ACROSS THE SPIDER-VERSE (SOUNDTRACK FROM AND INSPIRED BY THE MOTION PICTURE)"
        assertEquals(3, Match.albumScore(apple, "Spider-Man: Across the Spider-Verse (Soundtrack From and Inspired by the Motion Picture)"))
        assertEquals(3, Match.albumScore(apple, "Spider-Man: Across the Spider-Verse"))
        assertEquals(0, Match.albumScore(apple, "Heroes & Villains"))
        val items = JSONArray()
            .put(JSONObject().put("id", "1").put("attributes", JSONObject().put("name", "Heroes & Villains").put("artistName", "Metro Boomin")))
            .put(JSONObject().put("id", "2").put("attributes", JSONObject().put("name", apple).put("artistName", "Metro Boomin")))
        assertEquals(listOf("2"), Match.rankAlbums(items, AppleQuery("Spider-Man: Across the Spider-Verse", "Various Artists", "Metro Boomin", "", 0)))
    }

    @Test
    fun savedVariantIsSharpButLight() {
        val v = listOf(
            Triple(1078, 1438, 523_686) to "avc1.640028",
            Triple(830, 1106, 3_487_125) to "avc1.640020",
            Triple(1078, 1438, 4_734_328) to "avc1.640028",
            Triple(1080, 1440, 12_144_835) to "avc1.640028",
            Triple(1078, 1438, 3_576_937) to "hvc1.2.20000000.L123.B0",
            Triple(2048, 2732, 8_753_161) to "hvc1.2.20000000.H150.B0",
        )
        assertEquals(2, pickVariant(v, hevc = false))
        assertEquals(4, pickVariant(v, hevc = true))
    }
}

package com.rostomusic.app.bench

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import coil.size.Dimension
import kotlinx.coroutines.delay
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler
import java.net.URLStreamHandlerFactory

/**
 * Pictures for the bench: every album and artist photo is a flat colour with its name written on it,
 * so each frame shows which picture is on screen. Small pictures (lists) take 30 ms, large ones
 * (banners) 150 ms, like reading and decoding on a mid-range phone.
 */
class FakeArtFetcher(private val data: Uri, private val options: Options, private val context: Context) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val w = (options.size.width as? Dimension.Pixels)?.px ?: 400
        val h = (options.size.height as? Dimension.Pixels)?.px ?: 400
        val large = maxOf(w, h) > 300
        delay(if (large) 150 else 30)
        val (label, color) = describe(data)
        // Album 92: a real cover (the one of the user's PixelPlayer screenshot), for a side-by-side check.
        if (label == "ALBUM 92" && java.io.File("/tmp/bus.png").exists()) {
            val src = android.graphics.BitmapFactory.decodeFile("/tmp/bus.png")
            val scaled = Bitmap.createScaledBitmap(src, w.coerceIn(16, 900), h.coerceIn(16, 900), true)
            return DrawableResult(BitmapDrawable(context.resources, scaled), isSampled = false, dataSource = DataSource.DISK)
        }
        val bw = w.coerceIn(16, 900)
        val bh = h.coerceIn(16, 900)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(color)
        // A darker lower band, so the page colour taken from the lower edge differs per picture.
        val band = Paint().apply { this.color = darker(color) }
        canvas.drawRect(0f, bh * 0.75f, bw.toFloat(), bh.toFloat(), band)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            textSize = bh / 9f
            isFakeBoldText = true
        }
        if (label == "ALBUM 90") p.color = Color.rgb(230, 20, 140)
        canvas.drawText(label, bw * 0.06f, bh * 0.45f, p)
        return DrawableResult(BitmapDrawable(context.resources, bmp), isSampled = false, dataSource = DataSource.DISK)
    }

    class Factory(private val context: Context) : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher = FakeArtFetcher(data, options, context)
    }

    companion object {
        fun describe(uri: Uri): Pair<String, Int> {
            val s = uri.toString()
            return when {
                s.contains("apple-eminem") -> "APPLE EMINEM" to Color.rgb(30, 60, 90)
                s.contains("eminem") -> "PHOTO EMINEM" to Color.rgb(70, 45, 20)
                s.contains("lionhill") -> "PHOTO LION" to Color.rgb(150, 60, 110)
                // Album 90: black cover with a small magenta title; album 91: grey cover (neutral covers).
                (uri.getQueryParameter("a") ?: uri.lastPathSegment) == "90" -> "ALBUM 90" to Color.rgb(12, 12, 14)
                (uri.getQueryParameter("a") ?: uri.lastPathSegment) == "91" -> "ALBUM 91" to Color.rgb(128, 128, 126)
                (uri.getQueryParameter("a") ?: uri.lastPathSegment) == "92" -> "ALBUM 92" to Color.rgb(220, 150, 60)
                else -> {
                    val album = uri.getQueryParameter("a")?.toLongOrNull() ?: uri.lastPathSegment?.toLongOrNull() ?: 0L
                    val palette = listOf(
                        Color.rgb(200, 160, 20), Color.rgb(30, 90, 160), Color.rgb(160, 40, 40),
                        Color.rgb(40, 130, 80), Color.rgb(230, 230, 230), Color.rgb(90, 60, 150),
                    )
                    "ALBUM $album" to palette[(album % palette.size).toInt()]
                }
            }
        }

        // A white cover keeps a light lower edge (a light page, like Extreme), the others get darker.
        private fun darker(c: Int) = if (Color.red(c) > 200 && Color.green(c) > 200) Color.rgb(225, 225, 225)
            else Color.rgb(Color.red(c) * 6 / 10, Color.green(c) * 6 / 10, Color.blue(c) * 6 / 10)
    }
}

/**
 * Fake Internet for Deezer and Last.fm: answers after [delayMs], like a phone on mobile data.
 * Lion Hill has a photo and a biography; any other artist has nothing.
 */
object FakeNet : URLStreamHandlerFactory {
    @Volatile var delayMs = 200L
    /** Lion Hill's answers wait until the test opens the gate (a very slow network). */
    @Volatile var gate = java.util.concurrent.CountDownLatch(1)
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        runCatching { URL.setURLStreamHandlerFactory(this) }
    }

    override fun createURLStreamHandler(protocol: String): URLStreamHandler? = if (protocol != "https") null else object : URLStreamHandler() {
        override fun openConnection(u: URL): URLConnection = object : HttpURLConnection(u) {
            private val body: String by lazy {
                val q = u.toString()
                if (q.contains("Lion")) gate.await(20, java.util.concurrent.TimeUnit.SECONDS)
                Thread.sleep(delayMs)
                when {
                    q.contains("deezer") && q.contains("Lion") ->
                        """{"data":[{"name":"Lion Hill","picture_xl":"https://img.test/lionhill.jpg"}]}"""
                    q.contains("deezer") -> """{"data":[]}"""
                    q.contains("audioscrobbler") && q.contains("Lion") ->
                        """{"artist":{"url":"https://last.fm/lionhill","bio":{"content":"Lion Hill est une chanteuse malgache. Sa voix et ses textes en malgache l'ont fait connaitre dans tout le pays, et ses chansons passent a la radio depuis des annees."}}}"""
                    // Apple Music (concerts on Eminem's page): the web token, the artist search, the concerts page.
                    q.contains("music.apple.com/us/browse") -> "<html>devToken=eyJhbGciOiJFUzI1NiJ9.eyJleHAiOjk5OTk5OTk5OTl9.c2ln</html>"
                    q.contains("amp-api") && q.contains("types=artists") && q.contains("Eminem") ->
                        """{"results":{"artists":{"data":[{"id":"111051","attributes":{"name":"Eminem"}}]}}}"""
                    q.contains("amp-api") && q.contains("artists/111051") ->
                        """{"data":[{"id":"111051","attributes":{"name":"Eminem","artwork":{"url":"https://img.test/apple-eminem/{w}x{h}bb.jpg"}}}]}"""
                    // "Compléter les infos" on 8 Mile.
                    q.contains("amp-api") && q.contains("types=albums") && q.contains("8+Mile") ->
                        """{"results":{"albums":{"data":[{"id":"888","attributes":{"name":"8 Mile (Music from and Inspired by the Motion Picture)","artistName":"Eminem","isCompilation":false}}]}}}"""
                    q.contains("amp-api") && q.contains("types=songs") && q.contains("Lose+Yourself") ->
                        """{"results":{"songs":{"data":[$APPLE_LOSE_YOURSELF]}}}"""
                    q.contains("amp-api") && q.contains("albums/888") && q.contains("include=tracks") -> APPLE_8_MILE
                    q.contains("amp-api") && q.contains("albums/888") -> """{"data":[{"id":"888","attributes":{"name":"8 Mile"}}]}"""
                    q.contains("/concerts/artist/111051") -> APPLE_CONCERTS
                    else -> """{"error":6}"""
                }
            }
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy() = false
            override fun getResponseCode(): Int { body; return 200 }
            override fun getInputStream(): InputStream = ByteArrayInputStream(body.toByteArray())
        }
    }
}

private fun appleEvent(id: String, date: String, city: String, venue: String) =
    """{"title":"$city","subtitle":"$venue · sam. · 20:00","artwork":{"date":"$date","timeZone":"Europe/Paris"},""" +
        """"contentDescriptor":{"kind":"concert","identifiers":{"storeAdamID":"$id"},"url":"https://music.apple.com/fr/concerts/$id"}}"""

private val APPLE_CONCERTS = """<html><script type="application/json" id="serialized-server-data">[{"data":{"sections":[{"itemKind":"calendarEventLockup","items":[""" +
    listOf(
        appleEvent("ce.1", "2027-06-12T18:30:00Z", "Paris", "Stade de France"),
        appleEvent("ce.2", "2027-06-15T18:00:00Z", "Lyon", "Groupama Stadium"),
        appleEvent("ce.3", "2027-06-19T19:00:00Z", "Marseille", "Orange Vélodrome"),
        appleEvent("ce.4", "2027-07-02T18:00:00Z", "Bruxelles", "Stade Roi Baudouin"),
    ).joinToString(",") + """]}]}}]</script></html>"""

private val APPLE_LOSE_YOURSELF = """{"id":"8881","attributes":{"name":"Lose Yourself","artistName":"Eminem","albumName":"8 Mile (Music from and Inspired by the Motion Picture)",""" +
    """"albumArtistName":"Eminem","trackNumber":1,"discNumber":1,"durationInMillis":180500,"isrc":"USIR10211559","composerName":"Eminem, Jeff Bass & Luis Resto",""" +
    """"genreNames":["Soundtrack"],"releaseDate":"2002-10-29","contentRating":"explicit","url":"https://music.apple.com/us/album/8-mile/888?i=8881"}}"""

private val APPLE_8_MILE = """{"data":[{"id":"888","attributes":{"name":"8 Mile (Music from and Inspired by the Motion Picture)","artistName":"Eminem",""" +
    """"releaseDate":"2002-10-29","genreNames":["Soundtrack","Music"],"recordLabel":"Shady/Aftermath/Interscope","copyright":"℗ 2002 Interscope Records",""" +
    """"upc":"00606949354727","trackCount":16,"isCompilation":false,"artwork":{"url":"https://img.test/apple-8mile/{w}x{h}bb.jpg"}},""" +
    """"relationships":{"tracks":{"data":[$APPLE_LOSE_YOURSELF]}}}]}"""

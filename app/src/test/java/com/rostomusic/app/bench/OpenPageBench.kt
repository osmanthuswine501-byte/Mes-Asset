package com.rostomusic.app.bench

import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import android.os.Looper
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil.Coil
import coil.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onNodeWithTag
import com.rostomusic.app.MainActivity
import com.rostomusic.app.RostoApplication
import com.rostomusic.app.data.db.RostoDatabase
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.repo.LibraryRepository
import com.rostomusic.app.data.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeUp
import java.security.MessageDigest

/**
 * Frame-by-frame bench of the page openings filmed in the bug videos. Each case taps like a user,
 * then saves the screen at fixed times after the tap into build/bench/, so every frame can be checked
 * before a version is sent. Times are those of the app's own clock (animations); pictures and the
 * fake Internet run in real time alongside.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class OpenPageBench {
    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<RostoApplication>()
    private val out = File("build/bench").apply { mkdirs() }

    @Before
    fun seed() {
        FakeNet.install()
        FakeNet.gate = java.util.concurrent.CountDownLatch(1)
        // No playback service on the bench: the player stays disconnected, as before a song is chosen.
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.rostomusic.app.playback.PlaybackService::class.java))
        Coil.setImageLoader(
            ImageLoader.Builder(app).components { add(FakeArtFetcher.Factory(app)) }.crossfade(true).build()
        )
        val prefetcher = app.artistPrefetcher
        val library = field<LibraryRepository>(prefetcher, "library")
        val settings = field<SettingsStore>(prefetcher, "settings")
        val db = field<RostoDatabase>(library, "db")
        // Eminem's photo and bio were fetched on an earlier day; La Fouine and Ceasar have none.
        // Lion Hill was never looked up: its page has to ask the (slow) Internet.
        artistCache("Eminem", "https://img.test/eminem.jpg", "Marshall Bruce Mathers III alias Eminem est un rappeur americain, auteur-compositeur et producteur.")
        artistCache("La Fouine", "", "")
        artistCache("Ceasar", "", "")
        runBlocking {
            settings.setOnboardingDone(true)
            db.songs().upsert(SONGS)
        }
        waitUntil(5000) { library.songs.value.size == SONGS.size && library.artists.value.isNotEmpty() }
        // Let the background prefetch of the artist photos run, as it does after the app starts.
        repeat(40) { Thread.sleep(50); idle() }
    }

    @Test
    fun artistWithPhoto() = openFromTab("Artistes", "Eminem", "artist_photo")

    @Test
    fun artistWithoutPhoto() = openFromTab("Artistes", "La Fouine", "artist_nophoto")

    @Test
    fun artistBioLate() = openFromTab("Artistes", "Lion Hill", "artist_late")

    @Test
    fun album() = openFromTab("Albums", "Milliard", "album")

    @Test
    fun navBar() {
        launch()
        shot("nav_0_home")
        for ((i, tab) in listOf("Bibliothèque", "Artistes", "Réglages", "Accueil").withIndex()) {
            compose.onAllNodesWithText(tab).onFirst().performClick()
            for (t in listOf(0, 50, 120, 300)) {
                advanceTo(t)
                shot("nav_${i + 1}_${tab}_${"%03d".format(t)}ms")
            }
        }
    }

    /** Home, then the library in list and grid, songs and albums. */
    @Test
    fun screens() {
        launch()
        advance(1500)
        shot("s_home")
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1500)
        shot("s_lib_songs")
        compose.onAllNodesWithContentDescription("Vue grille").onFirst().performClick()
        advance(1500)
        shot("s_lib_songs_grid")
        compose.onAllNodesWithText("Albums  ", substring = true).onFirst().performClick()
        advance(1500)
        shot("s_lib_albums")
        compose.onAllNodesWithContentDescription("Vue grille").onFirst().performClick()
        advance(2000)
        shot("s_lib_albums_grid")
    }

    /** A song of the library becomes the current one (as after a tap), then plays, pauses and changes. */
    @Test
    fun tapSong() {
        launch()
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1500)
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val conn = vm!!.player
        val f = conn.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(conn) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val songs = SONGS.sortedBy { it.title.lowercase() }
        for ((i, s) in songs.take(3).withIndex()) {
            state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = songs, index = i, duration = s.duration)
            for (t in listOf(16, 50, 100, 200, 400, 800, 1500)) advance(if (t == 16) 16 else 50)
            advance(1500)
            shot("t_current_$i")
        }
        state.value = state.value.copy(isPlaying = false)
        advance(1500)
        shot("t_paused")
    }

    /** The home presets the user asked about, an artist page and an album page. */
    @Test
    fun homeModes() {
        val settings = field<SettingsStore>(app.artistPrefetcher, "settings")
        for (preset in listOf("artists", "discover", "shortcuts", "default")) {
            runBlocking { settings.setHomeLayout(com.rostomusic.app.domain.HomeConfig.encode(com.rostomusic.app.domain.HomeConfig.preset(preset))) }
            scenario?.close()
            launch()
            advance(2500)
            shot("h_$preset")
        }
        compose.onAllNodesWithText("Artistes").onFirst().performClick()
        advance(1500)
        shot("h_artists_tab")
        compose.onAllNodesWithText("Eminem").onFirst().performClick()
        advance(2500)
        shot("h_artist_page")
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        advance(1500)
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1500)
        compose.onAllNodesWithText("Albums  ", substring = true).onFirst().performClick()
        advance(1500)
        compose.onAllNodesWithText("Milliard").onFirst().performClick()
        advance(2500)
        shot("h_album_page")
    }

    /** Home hero card and the full player with a song playing. */
    @Test
    fun playerAndHero() {
        launch()
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val conn = vm!!.player
        val f = conn.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(conn) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val s = SONGS.first { it.title == "Rostova" }
        state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = SONGS, index = 0, duration = s.duration)
        advance(2500)
        shot("p_home_hero")
        vm!!.expandPlayer()
        advance(3000)
        shot("p_player")
    }

    /** The player shows the whole cover as a square (no cropping): width equals height, 28 dp corners aside. */
    @Test
    fun playerCoverIsWholeSquare() {
        launch()
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val conn = vm!!.player
        val f = conn.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(conn) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        vm!!.expandPlayer()
        val s = SONGS.first { it.title == "Rostova" }
        state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = SONGS, index = 4, duration = s.duration)
        advance(3000)
        val box = compose.onNodeWithTag("playerCover").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("cover not square: ${box.width} x ${box.height}", kotlin.math.abs(box.width - box.height) < 2f)
    }

    /**
     * This round's captures: home hero carousel (rest and mid-swipe), compact grid, settings,
     * the player on black, grey and colourful covers, the mini-player, and the green theme.
     */
    @Test
    fun roundM3e() {
        val settings = field<SettingsStore>(app.artistPrefetcher, "settings")
        runBlocking { settings.setHomeLayout(com.rostomusic.app.domain.HomeConfig.encode(com.rostomusic.app.domain.HomeConfig.preset("compact"))) }
        launch()
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val conn = vm!!.player
        val f = conn.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(conn) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val s = SONGS.first { it.title == "Rostova" }
        state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = SONGS, index = 0, duration = s.duration)
        advance(2500)
        shot("r_home_compact")
        runBlocking { settings.setHomeLayout(com.rostomusic.app.domain.HomeConfig.encode(com.rostomusic.app.domain.HomeConfig.preset("default"))) }
        advance(2500)
        shot("r_home_default")
        // Carousel: the next arrow, then a swipe filmed half-way.
        // The carousel's previous / next live in its accessibility actions (no arrows on the picture).
        fun carouselAction(label: String) {
            val matcher = androidx.compose.ui.test.SemanticsMatcher("action $label") { n ->
                n.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsActions.CustomActions) { null }?.any { a -> a.label == label } == true
            }
            val node = compose.onAllNodes(matcher).onFirst().fetchSemanticsNode()
            compose.runOnUiThread { node.config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].first { it.label == label }.action() }
        }
        carouselAction("Carte suivante")
        for (t in listOf(50, 150, 300, 1000)) { advance(if (t == 50) 50 else 100); shot("r_carousel_arrow_${"%04d".format(t)}ms") }
        carouselAction("Carte précédente")
        advance(1200)
        val swipeTarget = compose.onAllNodesWithText("Rostova").onFirst()
        swipeTarget.performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.2f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.2f, 0f))
        }
        advance(32)
        shot("r_carousel_midswipe")
        swipeTarget.performTouchInput { up() }
        advance(1500)
        // Scroll so the extended FAB folds.
        shot("r_home_fab")
        compose.onAllNodesWithText("Réglages").onFirst().performClick()
        advance(1500)
        shot("r_settings")
        compose.onAllNodesWithText("Accueil").onFirst().performClick()
        advance(1000)
        for ((name, song) in listOf(
            "black" to s.copy(id = 90, title = "Noir", album = "Noir", albumId = 90),
            "grey" to s.copy(id = 91, title = "Gris", album = "Gris", albumId = 91),
            "colour" to s,
        )) {
            state.value = com.rostomusic.app.playback.PlayerState(song = song, isPlaying = true, queue = listOf(song), index = 0, duration = song.duration)
            advance(2500)
            shot("r_mini_$name")
            vm!!.expandPlayer()
            advance(3000)
            shot("r_player_$name")
            vm!!.collapsePlayer()
            advance(1500)
        }
        // Green theme (no wallpaper colours).
        runBlocking { settings.setDynamicColor(false); settings.setAccent(0xFF2E7D32.toInt()) }
        advance(2500)
        shot("r_green_home")
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1500)
        shot("r_green_library")
        compose.onAllNodesWithText("Réglages").onFirst().performClick()
        advance(1500)
        shot("r_green_settings")
    }

    /** Round 1.9.9: player (artists, connected group), lyrics header, acrylic sheet, current rows. */
    @Test
    fun round199() {
        launch()
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val s = SONGS.first { it.title == "Rostova" }.let { it.copy(artist = "La Fouine & Lion Hill") }
        state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = SONGS, index = 0, duration = s.duration)
        advance(1500)
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1500)
        shot("q_library_current")
        vm!!.expandPlayer()
        advance(3000)
        shot("q_player")
        vm!!.expandPlayer(com.rostomusic.app.ui.PlayerPanel.LYRICS)
        advance(2500)
        shot("q_lyrics")
        vm!!.expandPlayer(com.rostomusic.app.ui.PlayerPanel.QUEUE)
        advance(2500)
        shot("q_queue")
        vm!!.expandPlayer()
        advance(1500)
        compose.onAllNodesWithContentDescription("Plus d’options").onFirst().performClick()
        advance(1500)
        shot("q_sheet")
        // Artist link: opens the artist page.
        androidx.test.espresso.Espresso.pressBack()
        advance(1000)
        // Two artists: the line opens the "Choisir un artiste" sheet (1.12.0).
        compose.onAllNodesWithText("La Fouine, Lion Hill").onFirst().performClick()
        advance(2500)
        shot("q_artist_from_player")
    }

    /** Round 1.9.10: home card carousels (rest and mid-swipe), artist photos, settings theme sheet. */
    @Test
    fun round1910() {
        val settings = field<SettingsStore>(app.artistPrefetcher, "settings")
        for (preset in listOf("artists", "pinned", "default")) {
            runBlocking { settings.setHomeLayout(com.rostomusic.app.domain.HomeConfig.encode(com.rostomusic.app.domain.HomeConfig.preset(preset))) }
            scenario?.close()
            launch()
            advance(2500)
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
            advance(1500)
            shot("v_home_$preset")
        }
        // Mid-swipe on the first card carousel found ("Vos artistes" in the pinned preset may differ).
        compose.onAllNodesWithText("Eminem").onFirst().performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.6f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.6f, 0f))
        }
        advance(32)
        shot("v_carousel_midswipe")
        compose.onAllNodesWithText("Eminem").onFirst().performTouchInput { up() }
        advance(1500)
        compose.onAllNodesWithText("Réglages").onFirst().performClick()
        advance(1500)
        compose.onAllNodesWithText("Thème").onFirst().performClick()
        advance(1500)
        shot("v_theme_sheet")
    }

    /** Round 1.9.11: player per the mockup (three covers), cover swipe, plain home rows, artist carousel. */
    @Test
    fun round1911() {
        launch()
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val base = SONGS.first { it.title == "Rostova" }
        val queue = SONGS + listOf(base.copy(id = 90, title = "Noir", album = "Noir", albumId = 90))
        for ((name, i) in listOf("orange" to 4, "rose" to 6, "dark" to queue.lastIndex)) {
            val s = queue[i]
            state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = queue, index = i, duration = s.duration, shuffle = name == "rose")
            vm!!.expandPlayer()
            advance(3000)
            shot("w_player_$name")
        }
        val s = queue[4]
        state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = queue, index = 4, duration = s.duration)
        advance(2000)
        compose.onNodeWithTag("playerCover").performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.25f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.2f, 0f))
        }
        advance(32)
        shot("w_cover_midswipe")
        compose.onNodeWithTag("playerCover").performTouchInput { up() }
        advance(1500)
        shot("w_cover_after")
        vm!!.collapsePlayer()
        advance(1500)
        val settings = field<SettingsStore>(app.artistPrefetcher, "settings")
        for (preset in listOf("artists", "default")) {
            runBlocking { settings.setHomeLayout(com.rostomusic.app.domain.HomeConfig.encode(com.rostomusic.app.domain.HomeConfig.preset(preset))) }
            scenario?.close()
            launch()
            advance(2500)
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
            advance(1500)
            shot("w_home_$preset")
        }
    }

    /** Round 1.9.12: player colours (PixelPlayer roles, Tonal Spot) light and dark, queue rows and gestures. */
    @Test
    fun round1912() {
        val settings = field<SettingsStore>(app.artistPrefetcher, "settings")
        val base = SONGS.first { it.title == "Rostova" }
        val bus = base.copy(id = 92, title = "DORENJY (avec Bob Tobias)", artist = "Tefihaja", album = "Dorenjy", albumId = 92)
        val queue = listOf(bus) + SONGS + listOf(base.copy(id = 90, title = "Noir", album = "Noir", albumId = 90))
        for (mode in listOf(com.rostomusic.app.data.settings.ThemeMode.LIGHT, com.rostomusic.app.data.settings.ThemeMode.DARK)) {
            runBlocking { settings.setThemeMode(mode) }
            scenario?.close()
            launch()
            var vm: com.rostomusic.app.ui.AppViewModel? = null
            scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
            val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
            val tag = mode.name.lowercase()
            for ((name, i) in listOf("bus" to 0, "orange" to 5, "rose" to 7, "noir" to queue.lastIndex)) {
                val s = queue[i]
                state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = queue, index = i, duration = s.duration, repeat = com.rostomusic.app.domain.QueueOps.Repeat.ALL)
                vm!!.expandPlayer()
                advance(3000)
                shot("x_player_${tag}_$name")
            }
            if (mode == com.rostomusic.app.data.settings.ThemeMode.LIGHT) {
                val s = queue[0]
                state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = queue, index = 0, duration = s.duration)
                vm!!.expandPlayer(com.rostomusic.app.ui.PlayerPanel.QUEUE)
                advance(2500)
                shot("x_queue")
                compose.onAllNodesWithText("Lose Yourself").onFirst().performTouchInput {
                    down(center); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.15f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(-width * 0.15f, 0f))
                }
                advance(32)
                shot("x_queue_swipe_left")
                compose.onAllNodesWithText("Lose Yourself").onFirst().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(width * 0.05f, 0f)); cancel() }
                advance(1200)
                compose.onAllNodesWithText("Without Me").onFirst().performTouchInput {
                    down(center); moveBy(androidx.compose.ui.geometry.Offset(width * 0.15f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(width * 0.15f, 0f))
                }
                advance(32)
                shot("x_queue_swipe_right")
                compose.onAllNodesWithText("Without Me").onFirst().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(-width * 0.05f, 0f)); cancel() }
                advance(1200)
                compose.onAllNodesWithText("Mockingbird").onFirst().performTouchInput {
                    down(center); advanceEventTime(800); moveBy(androidx.compose.ui.geometry.Offset(0f, -height * 1.2f)); moveBy(androidx.compose.ui.geometry.Offset(0f, -height * 0.6f))
                }
                advance(200)
                shot("x_queue_drag")
                compose.onAllNodesWithText("Mockingbird").onFirst().performTouchInput { up() }
                advance(800)
            }
        }
        runBlocking { settings.setThemeMode(com.rostomusic.app.data.settings.ThemeMode.SYSTEM) }
    }

    /** Round 1.9.13: swipe to reveal (queue, songs, albums), queue in the app colours, album favourites, cover pages on surface roles. */
    @Test
    fun round1913() {
        launch()
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        fun swipe(text: String, dx: Float) {
            compose.onAllNodesWithText(text).onFirst().performTouchInput {
                down(center); moveBy(androidx.compose.ui.geometry.Offset(dx * 0.5f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(dx * 0.5f, 0f)); up()
            }
            advance(800)
        }
        // Taps the revealed button: the strip sits on the start edge of the screen, level with the row.
        fun tapStrip(text: String) {
            val y = compose.onAllNodesWithText(text).onFirst().fetchSemanticsNode().boundsInRoot.center.y
            compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(56f * density, y)) }
        }
        // Swiped songs must be up next: the songs already played are folded since 1.14.0 (51).
        state.value = com.rostomusic.app.playback.PlayerState(song = SONGS[0], isPlaying = true, queue = SONGS, index = 0, duration = SONGS[0].duration)
        vm!!.expandPlayer(com.rostomusic.app.ui.PlayerPanel.QUEUE)
        advance(2500)
        shot("y_queue")
        swipe("Lose Yourself", 300f)
        shot("y_queue_heart")
        tapStrip("Lose Yourself")
        advance(150)
        shot("y_queue_heart_tapped")
        advance(1200)
        swipe("Without Me", -300f)
        shot("y_queue_bin")
        swipe("Without Me", 300f)
        // The song changes: the queue keeps its colours.
        state.value = com.rostomusic.app.playback.PlayerState(song = SONGS[6], isPlaying = true, queue = SONGS, index = 6, duration = SONGS[6].duration)
        advance(2000)
        shot("y_queue_other_song")
        vm!!.collapsePlayer()
        advance(1500)
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1500)
        swipe("Milliard", 300f)
        shot("y_songs_heart")
        compose.onAllNodesWithText("Albums  ", substring = true).onFirst().performClick()
        advance(1500)
        swipe("8 Mile", 300f)
        shot("y_albums_heart")
        tapStrip("8 Mile")
        advance(1500)
        compose.onAllNodesWithText("Favoris").onFirst().performClick()
        advance(1200)
        shot("y_albums_favorites")
        compose.onAllNodesWithText("Favoris").onFirst().performClick()
        advance(800)
        compose.onAllNodesWithContentDescription("Vue grille").onFirst().performClick()
        advance(1500)
        swipe("Encore", 200f)
        shot("y_albums_grid_heart")
        compose.onAllNodesWithText("Rostova").onFirst().performClick()
        advance(2500)
        shot("y_album_page")
    }

    /** Round 1.9.15: the audit fixes (home, library rows, queue title, sheet, page facts), then the same screens at 200 % text. */
    /** 1.11.0: "Compléter les infos" for an album and for one of its songs; the artist banner with Apple's photo. */
    @Test
    fun fillFromApple() {
        launch()
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(800)
        compose.onAllNodesWithText("Albums  ", substring = true).onFirst().performClick()
        advance(800)
        compose.onAllNodesWithText("8 Mile").onFirst().performClick()
        repeat(15) { advance(100) }
        // The page's ⋮ comes after the song rows' ⋯ in the tree.
        compose.onAllNodesWithContentDescription("Plus d’options").onLast().performClick()
        advance(800)
        shot("v111_album_menu")
        compose.onAllNodesWithText("Compléter les infos depuis Apple Music").onFirst().performClick()
        repeat(40) { advance(100) }
        shot("v111_fill_album")
        compose.onNodeWithTag("fillList").performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.2f) }
        advance(1200)
        shot("v111_fill_album_2")
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        advance(800)
        compose.onAllNodesWithContentDescription("Plus d’options").onFirst().performClick()
        advance(800)
        compose.onAllNodesWithText("Compléter les infos depuis Apple Music").onFirst().performClick()
        repeat(40) { advance(100) }
        shot("v111_fill_song")
        // The artist page: Apple's photo is fetched on the first visit and shown from the second.
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        advance(800)
        compose.onAllNodesWithText("Artistes").onLast().performClick()
        advance(800)
        compose.onAllNodesWithText("Eminem").onFirst().performClick()
        repeat(30) { advance(100) }
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        advance(1000)
        compose.onAllNodesWithText("Eminem").onFirst().performClick()
        repeat(20) { advance(100) }
        shot("v111_artist_apple_photo")
    }

    /** 1.10.0: the artist page lists Apple Music's upcoming concerts (three, then "Tout afficher"). */
    @Test
    fun artistConcerts() {
        launch()
        compose.onAllNodesWithText("Artistes").onFirst().performClick()
        advance(800)
        compose.onAllNodesWithText("Eminem").onFirst().performClick()
        FakeNet.gate.countDown()
        repeat(40) { advance(100) }
        swipeUntil("Concerts à venir")
        shot("v110_concerts")
        // 1.12.0: three dates on the page, every date behind the section's "Tout voir".
        compose.onAllNodesWithText("Tout afficher").onFirst().performClick()
        advance(1500)
        shot("v110_concerts_all")
        // A date opens its details: tickets and calendar.
        compose.onAllNodesWithText("Bruxelles").onFirst().performClick()
        advance(1500)
        shot("v113_concert_sheet")
    }

    /** 1.13.0 redesign: settings (palettes, diagnostics), statistics, song info. */
    @Test
    fun round1130() {
        val db = field<RostoDatabase>(field<LibraryRepository>(app.artistPrefetcher, "library"), "db")
        val now = System.currentTimeMillis()
        runBlocking {
            SONGS.take(6).forEachIndexed { i, s ->
                repeat(6 - i) { db.history().insert(com.rostomusic.app.data.db.HistoryEntry(songId = s.id, playedAt = now - it * 3_600_000L, listenedMs = 180_000)) }
            }
        }
        launch()
        compose.onAllNodesWithText("Réglages").onFirst().performClick()
        advance(1500)
        shot("v113_settings")
        swipeRootUntil("Journaux de diagnostic")
        shot("v113_settings_diag")
        swipeRootUntil("Statistiques", down = true)
        compose.onNodeWithText("Statistiques").performClick()
        advance(2000)
        shot("v113_stats")
        compose.onAllNodesWithText("Artistes").onLast().performClick()
        advance(800)
        shot("v113_stats_artists")
        androidx.test.espresso.Espresso.pressBack()
        advance(1000)
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        vm!!.songMenu.value = com.rostomusic.app.ui.SongMenu(SONGS.first())
        advance(1000)
        compose.onAllNodesWithText("Infos du morceau").onFirst().performClick()
        advance(2500)
        shot("v113_info")
    }

    /** 1.13.1: home Discover, the live journal, the artist picker. */
    @Test
    fun round1131() {
        com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "« Album » : aucune animation")
        launch()
        advance(1500)
        runCatching { swipeRootUntil("Découvrir") }
        shot("v1131_home_discover")
        compose.onAllNodesWithText("Réglages").onFirst().performClick()
        advance(1500)
        swipeRootUntil("Journal en direct")
        compose.onNodeWithText("Journal en direct").performClick()
        advance(1200)
        shot("v1131_journal")
        androidx.test.espresso.Espresso.pressBack()
        advance(800)
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        vm!!.songMenu.value = com.rostomusic.app.ui.SongMenu(SONGS.first())
        advance(1000)
        compose.onAllNodesWithText("Infos du morceau").onFirst().performClick()
        advance(2500)
        shot("v1131_info")
        androidx.test.espresso.Espresso.pressBack()
        advance(800)
        compose.onAllNodesWithText("Artistes").onFirst().performClick()
        advance(800)
        compose.onAllNodesWithText("La Fouine").onFirst().performClick()
        repeat(30) { advance(100) }
        compose.onRoot().performTouchInput { swipeUp() }
        advance(1200)
        shot("v1132_artist_songs")
    }

    /** 1.12.1: the mini-player's artist, tapped on that artist's own page, never stacks a copy of it. */
    @Test
    fun samePageOpensOnce() {
        launch()
        compose.onAllNodesWithText("Artistes").onFirst().performClick()
        advance(800)
        compose.onAllNodesWithText("La Fouine").onFirst().performClick()
        repeat(20) { advance(100) }
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val s = SONGS.first { it.title == "Rostova" }
        state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = SONGS, index = 0, duration = s.duration)
        advance(1500)
        // The mini-player's artist line, tapped three times while its page is open.
        repeat(3) {
            compose.onAllNodesWithText("La Fouine").onLast().performClick()
            advance(1200)
        }
        shot("v1121_same_page")
        androidx.test.espresso.Espresso.pressBack()
        repeat(15) { advance(100) }
        shot("v1121_after_back")
        org.junit.Assert.assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasTestTag("collectionList")).fetchSemanticsNodes().size)
    }

    /** 1.12.0: artist page (top 5, pill, see-all pages), artist picker, the new lyrics page with its translation. */
    @Test
    fun round1120() {
        launch()
        compose.onAllNodesWithText("Artistes").onFirst().performClick()
        advance(800)
        compose.onAllNodesWithText("Eminem").onFirst().performClick()
        FakeNet.gate.countDown()
        repeat(40) { advance(100) }
        shot("v112_artist")
        // The banner pill scrolls down to the concerts.
        compose.onAllNodesWithText("Concerts à venir").onFirst().performClick()
        advance(1500)
        shot("v112_artist_pill")
        val seeAll = compose.onAllNodesWithContentDescription("Tout voir").fetchSemanticsNodes().size
        for (i in 0 until seeAll) {
            compose.onAllNodesWithContentDescription("Tout voir")[i].performClick()
            advance(1500)
            shot("v112_see_all_$i")
            androidx.test.espresso.Espresso.pressBack()
            advance(1200)
        }

        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val s = SONGS.first { it.title == "Rostova" }.let { it.copy(artist = "La Fouine & Lion Hill") }
        val db = field<RostoDatabase>(field<LibraryRepository>(app.artistPrefetcher, "library"), "db")
        runBlocking {
            db.lyrics().put(com.rostomusic.app.data.db.LyricsEntity(s.id, "[00:00.00]<00:00.00>Rostova <00:01.00>dans <00:02.00>la <00:03.00>nuit\n[00:05.00]On avance sans bruit\n[00:09.00]Les lumieres de la ville\n[00:13.00]Et le monde tient a un fil", "USER", 0))
        }
        val lang = java.util.Locale.getDefault().language
        File(app.filesDir, "lyrics_tr").apply { mkdirs() }.resolve("apple_${s.id}.json").writeText(
            org.json.JSONObject().put(lang, org.json.JSONObject()
                .put("0", "Rostova in the night").put("5000", "We move without a sound")
                .put("9000", "The city lights").put("13000", "And the world hangs by a thread")).toString(),
        )
        state.value = com.rostomusic.app.playback.PlayerState(song = s, isPlaying = true, queue = SONGS, index = 0, duration = s.duration)
        advance(1500)
        vm!!.expandPlayer()
        advance(3000)
        compose.onAllNodesWithContentDescription("Sortie audio").onFirst().performClick()
        advance(1500)
        shot("v113_output")
        androidx.test.espresso.Espresso.pressBack()
        advance(1000)
        // Two artists: the line under the cover opens the picker.
        compose.onAllNodesWithText("La Fouine, Lion Hill").onFirst().performClick()
        advance(1500)
        shot("v112_picker")
        androidx.test.espresso.Espresso.pressBack()
        advance(1000)
        vm!!.expandPlayer(com.rostomusic.app.ui.PlayerPanel.LYRICS)
        advance(3000)
        shot("v112_lyrics")
        compose.onAllNodesWithText("Traduire", substring = true).onFirst().performClick()
        repeat(20) { advance(100) }
        shot("v112_lyrics_translated")
        compose.onAllNodesWithContentDescription("Plus d’options").onLast().performClick()
        advance(1000)
        shot("v112_lyrics_menu")
    }

    @Test
    fun round1915() {
        for (scale in listOf(1f, 2f)) {
            org.robolectric.RuntimeEnvironment.setFontScale(scale)
            scenario?.close()
            launch()
            val tag = if (scale > 1f) "big_" else ""
            var vm: com.rostomusic.app.ui.AppViewModel? = null
            scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
            advance(1500)
            shot("z_${tag}home")
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.3f) }
            advance(1500)
            shot("z_${tag}home_scrolled")
            compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
            advance(1500)
            shot("z_${tag}songs")
            compose.onAllNodesWithText("Albums  ", substring = true).onFirst().performClick()
            advance(1200)
            compose.onAllNodesWithText("Rostova").onFirst().performClick()
            advance(2500)
            shot("z_${tag}album_page")
            val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
            state.value = com.rostomusic.app.playback.PlayerState(song = SONGS[4], isPlaying = true, queue = SONGS, index = 4, duration = SONGS[4].duration)
            vm!!.expandPlayer()
            advance(2500)
            shot("z_${tag}player")
            compose.onAllNodesWithContentDescription("Plus d’options").onFirst().performClick()
            advance(1200)
            shot("z_${tag}sheet")
            scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            advance(800)
            vm!!.expandPlayer(com.rostomusic.app.ui.PlayerPanel.QUEUE)
            advance(2500)
            shot("z_${tag}queue")
        }
        org.robolectric.RuntimeEnvironment.setFontScale(1f)
    }

    // ---------------------------------------------------------------------------------------------

    private var clock = 0

    private fun openFromTab(tab: String, item: String, name: String) {
        launch()
        // Albums are a tab of the library now; the other tabs are in the bottom bar.
        if (tab == "Albums") {
            compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
            advance(800)
            compose.onAllNodesWithText("Albums  ", substring = true).onFirst().performClick()
        } else {
            compose.onAllNodesWithText(tab).onFirst().performClick()
        }
        advance(800)
        shot("${name}_00_list")
        compose.onAllNodesWithText(item).onFirst().performClick()
        clock = 0
        val frames = if (name == "artist_late") FRAMES + listOf(1100, 1200, 1300, 1400, 1600, 2000) else FRAMES
        for (t in frames) {
            advanceTo(t)
            shot("${name}_1_open_${"%04d".format(t)}ms")
            if (t == 300) bars(name)
            // Lion Hill's biography arrives one second after the page opened.
            if (t == 1000) { FakeNet.gate.countDown() }
        }
        ActivityScenario::class.java // keep import
        FakeNet.gate.countDown()
        scenario?.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        clock = 0
        for (t in listOf(0, 50, 100, 200, 300, 500)) {
            advanceTo(t)
            shot("${name}_2_back_${"%04d".format(t)}ms")
        }
    }

    private var scenario: ActivityScenario<MainActivity>? = null

    /** Swipes the page up, a frame-stepped gesture at a time, until [text] is on screen (at most 12 swipes). */
    private fun swipeRootUntil(text: String, down: Boolean = false) {
        repeat(15) {
            val shown = compose.onAllNodesWithText(text).fetchSemanticsNodes().any { n ->
                val b = n.boundsInRoot
                b.top > 150f && b.bottom < 2200f
            }
            if (shown) return
            compose.onRoot().performTouchInput { if (down) swipeDown(startY = bottom * 0.3f, endY = bottom * 0.6f) else swipeUp(startY = bottom * 0.75f, endY = bottom * 0.4f) }
            advance(900)
        }
    }

    private fun swipeUntil(text: String) {
        repeat(12) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()) {
                compose.onNodeWithTag("collectionList").performTouchInput { swipeUp(startY = bottom * 0.7f, endY = bottom * 0.45f) }
                advance(1200)
                return
            }
            compose.onNodeWithTag("collectionList").performTouchInput { swipeUp(startY = bottom * 0.85f, endY = bottom * 0.25f) }
            advance(1200)
        }
    }

    private fun launch() {
        compose.mainClock.autoAdvance = false
        scenario = ActivityScenario.launch(MainActivity::class.java)
        advance(1500)
    }

    /** Moves the app clock to [t] ms after the tap, one 16 ms frame at a time, with real time passing too. */
    private fun advanceTo(t: Int) {
        if (t > clock) advance(t - clock)
        clock = t
    }

    private fun advance(ms: Int) {
        var left = ms
        while (left > 0) {
            val step = minOf(16, left)
            Thread.sleep(step.toLong())
            idle()
            compose.mainClock.advanceTimeBy(step.toLong())
            left -= step
        }
        idle()
    }

    /** Writes whether the status / navigation bar icons are dark (for a light page) at 300 ms. */
    private fun bars(name: String) {
        scenario?.onActivity { a ->
            val c = androidx.core.view.WindowCompat.getInsetsController(a.window, a.window.decorView)
            File(out, "bars.txt").appendText("$name: status icons ${if (c.isAppearanceLightStatusBars) "DARK" else "LIGHT"}, nav icons ${if (c.isAppearanceLightNavigationBars) "DARK" else "LIGHT"}\n")
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun shot(name: String) {
        compose.onRoot().captureRoboImage(File(out, "$name.png").path)
    }

    private fun waitUntil(ms: Long, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond() && System.currentTimeMillis() < end) { Thread.sleep(20); idle() }
        check(cond()) { "bench data not ready" }
    }

    private fun artistCache(name: String, image: String, bio: String) {
        val dir = File(app.filesDir, "artist_info").apply { mkdirs() }
        val hash = MessageDigest.getInstance("SHA-1").digest(name.lowercase().toByteArray()).joinToString("") { "%02x".format(it) }
        File(dir, "$hash.json").writeText(
            JSONObject().put("image", image).put("bio", bio).put("url", "").put("at", System.currentTimeMillis()).toString()
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(owner: Any, name: String): T =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner) as T

    companion object {
        val FRAMES = listOf(0, 16, 33, 50, 83, 116, 150, 200, 250, 300, 400, 600, 1000)

        private fun song(id: Long, title: String, artist: String, album: String, albumId: Long, track: Int) = Song(
            id = id, title = title, artist = artist, album = album, albumArtist = artist, albumId = albumId,
            genre = "Rap", year = 2025, track = track, disc = 1, duration = 180_000, size = 4_000_000,
            path = "/music/$artist/$title.mp3", folder = "/music/$artist", mime = "audio/mpeg", bitrate = 320_000,
            composer = "", dateAdded = 1_700_000_000L + id, dateModified = 1_700_000_000L + id,
        )

        val SONGS = listOf(
            song(1, "Milliard", "Ceasar", "Milliard", 10, 1),
            song(2, "Lose Yourself", "Eminem", "8 Mile", 11, 1),
            song(3, "Without Me", "Eminem", "The Eminem Show", 12, 2),
            song(4, "Mockingbird", "Eminem", "Encore", 13, 3),
            song(5, "Rostova", "La Fouine", "Rostova", 14, 1),
            song(6, "Ma meilleure", "La Fouine", "Drôle de parcours", 15, 1),
            song(7, "Tia vola", "Lion Hill", "Angala Fitia", 16, 1),
        )
    }
}

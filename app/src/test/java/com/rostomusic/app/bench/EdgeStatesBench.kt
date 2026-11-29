package com.rostomusic.app.bench

import android.os.Looper
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil.Coil
import coil.ImageLoader
import com.github.takahirom.roborazzi.captureRoboImage
import com.rostomusic.app.MainActivity
import com.rostomusic.app.RostoApplication
import com.rostomusic.app.data.db.RostoDatabase
import com.rostomusic.app.data.repo.LibraryRepository
import com.rostomusic.app.data.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The states and sizes the main bench never shows: an empty library, the music access refused,
 * a phone held sideways and a tablet. Pictures go to build/bench/ (prefix "e_").
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class EdgeStatesBench {
    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<RostoApplication>()
    private val out = File("build/bench").apply { mkdirs() }
    private var scenario: ActivityScenario<MainActivity>? = null

    private fun prepare(onboardingDone: Boolean, songs: Boolean) {
        shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.rostomusic.app.playback.PlaybackService::class.java))
        Coil.setImageLoader(ImageLoader.Builder(app).components { add(FakeArtFetcher.Factory(app)) }.build())
        val library = field<LibraryRepository>(app.artistPrefetcher, "library")
        val settings = field<SettingsStore>(app.artistPrefetcher, "settings")
        val db = field<RostoDatabase>(library, "db")
        runBlocking {
            settings.setOnboardingDone(onboardingDone)
            if (songs) db.songs().upsert(OpenPageBench.SONGS)
        }
        if (songs) waitUntil(5000) { library.songs.value.size == OpenPageBench.SONGS.size }
        compose.mainClock.autoAdvance = false
        scenario = ActivityScenario.launch(MainActivity::class.java)
        advance(1500)
    }

    @Test
    fun emptyLibrary() {
        prepare(onboardingDone = true, songs = false)
        shot("e_empty_home")
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1200)
        shot("e_empty_library")
    }

    @Test
    fun accessRefused() {
        prepare(onboardingDone = false, songs = false)
        shot("e_access_ask")
        compose.onAllNodesWithText("Autoriser l’accès à la musique").onFirst().performClick()
        advance(300)
        // The system dialog is answered "Refuse".
        scenario?.onActivity { a ->
            val req = shadowOf(a).lastRequestedPermission
            println("PERMREQ code=${req?.requestCode} perms=${req?.requestedPermissions?.toList()}")
            val denied = IntArray(req.requestedPermissions.size) { android.content.pm.PackageManager.PERMISSION_DENIED }
            val data = android.content.Intent()
                .putExtra(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions.EXTRA_PERMISSIONS, req.requestedPermissions)
                .putExtra(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions.EXTRA_PERMISSION_GRANT_RESULTS, denied)
            val delivered = (a as androidx.activity.ComponentActivity).activityResultRegistry.dispatchResult(req.requestCode, android.app.Activity.RESULT_OK, data)
            println("PERMREQ delivered=$delivered")
        }
        advance(1200)
        shot("e_access_refused")
    }

    @Test
    @Config(qualifiers = "w860dp-h400dp-land-xhdpi")
    fun phoneSideways() = tour("e_land")

    @Test
    @Config(qualifiers = "w800dp-h1280dp-xhdpi")
    fun tablet() = tour("e_tablet")

    private fun tour(prefix: String) {
        prepare(onboardingDone = true, songs = true)
        shot("${prefix}_home")
        if (prefix == "e_land") {
            // Tabs hidden sideways: the menu button opens them over the page.
            compose.onNodeWithContentDescription("Ouvrir la navigation").performClick()
            advance(1200)
            shot("${prefix}_home_nav")
        }
        compose.onAllNodesWithText("Bibliothèque").onFirst().performClick()
        advance(1500)
        shot("${prefix}_library")
        if (prefix == "e_land") {
            compose.onNodeWithContentDescription("Ouvrir la navigation").performClick()
            advance(1200)
            shot("${prefix}_library_nav")
            androidx.test.espresso.Espresso.pressBack()
            advance(1200)
            shot("${prefix}_library_closed")
        }
        var vm: com.rostomusic.app.ui.AppViewModel? = null
        scenario?.onActivity { vm = androidx.lifecycle.ViewModelProvider(it)[com.rostomusic.app.ui.AppViewModel::class.java] }
        val f = vm!!.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(vm!!.player) as kotlinx.coroutines.flow.MutableStateFlow<com.rostomusic.app.playback.PlayerState>
        val songs = OpenPageBench.SONGS
        state.value = com.rostomusic.app.playback.PlayerState(song = songs[4], isPlaying = true, queue = songs, index = 4, duration = songs[4].duration)
        vm!!.expandPlayer()
        advance(2500)
        shot("${prefix}_player")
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

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun shot(name: String) = compose.onRoot().captureRoboImage(File(out, "$name.png").path)

    private fun waitUntil(ms: Long, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (!cond() && System.currentTimeMillis() < end) { Thread.sleep(20); idle() }
        check(cond()) { "bench data not ready" }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(owner: Any, name: String): T =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner) as T
}

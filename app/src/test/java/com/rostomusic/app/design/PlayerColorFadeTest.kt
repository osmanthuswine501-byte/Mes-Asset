package com.rostomusic.app.design

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rostomusic.app.core.design.LocalReduceMotion
import com.rostomusic.app.core.design.RostoTheme
import com.rostomusic.app.core.design.prepareCoverScheme
import com.rostomusic.app.core.design.rememberPlayerScheme
import com.rostomusic.app.data.settings.Settings
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * The player's page colour when the song changes, read frame by frame (16 ms) as in the user's videos:
 * it starts on the first frames, moves in small steps (no jump) and lands in about 300 ms.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class PlayerColorFadeTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun songChangeFadesSmoothly() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        // The bench's fake covers: album 2 is red, album 1 is blue.
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(ctx).components { add(com.rostomusic.app.bench.FakeArtFetcher.Factory(ctx)) }.build())
        val red = android.net.Uri.parse("content://media/external/audio/albumart/2")
        val blue = android.net.Uri.parse("content://media/external/audio/albumart/1")
        var model by mutableStateOf<Any>(red)
        var page = Color.Unspecified
        var ready by mutableStateOf(false)
        rule.setContent {
            RostoTheme(Settings()) {
                androidx.compose.runtime.CompositionLocalProvider(LocalReduceMotion provides false) {
                    // As the player does for the previous and next songs.
                    androidx.compose.runtime.LaunchedEffect(Unit) { prepareCoverScheme(ctx, red, false); prepareCoverScheme(ctx, blue, false); ready = true }
                    page = rememberPlayerScheme(model, Color.Gray).primaryContainer
                }
            }
        }
        rule.mainClock.autoAdvance = false
        val end0 = System.currentTimeMillis() + 20_000
        while (!ready && System.currentTimeMillis() < end0) {
            Thread.sleep(20)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(20)
        }
        assertTrue("covers prepared", ready)
        repeat(30) { rule.mainClock.advanceTimeByFrame() }
        val start = page
        model = blue
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        val trace = mutableListOf<Color>()
        repeat(40) { rule.mainClock.advanceTimeByFrame(); trace += page }
        val end = trace.last()
        fun dist(a: Color, b: Color) = abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)
        val total = dist(start, end)
        val steps = (listOf(start) + trace).zipWithNext { a, b -> dist(a, b) / total }
        val first = trace.indexOfFirst { dist(it, start) > 0.01f * total }
        val landed = trace.indexOfFirst { dist(it, end) < 0.01f * total }
        println("fade: start=$start end=$end firstMove=${first}f landed=${landed}f (${landed * 16} ms) biggestStep=${"%.2f".format(steps.max())}")
        File("/tmp/fade_trace.csv").writeText((listOf(start) + trace).joinToString("\n") { "%.4f,%.4f,%.4f".format(it.red, it.green, it.blue) })
        assertTrue("starts within 0.1 s (frame $first)", first in 0..6)
        assertTrue("no jump: biggest step ${steps.max()}", steps.max() < 0.25f)
        assertTrue("lands in about 300 ms (frame $landed)", landed in 8..30)
    }
}

package com.rostomusic.app.ui.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rostomusic.app.core.design.RostoTheme
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.settings.Settings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A song becoming the current one (and leaving it) morphs its card frame by frame without
 * throwing: the springs overshoot, and a negative padding or corner used to close the app.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class SongCardMorphTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun morphInAndOutFrameByFrame() {
        var current by mutableStateOf(false)
        val song = Song(
            id = 1, title = "Rostova", artist = "La Fouine", album = "Rostova", albumArtist = "La Fouine", albumId = 1, genre = "",
            year = 2025, track = 1, disc = 1, duration = 200_000, size = 0, path = "/music/rostova.mp3", folder = "/music",
            mime = "audio/mpeg", bitrate = 320, composer = "", dateAdded = 1_700_000_000_000, dateModified = 0,
        )
        rule.mainClock.autoAdvance = false
        rule.setContent {
            RostoTheme(Settings()) {
                androidx.compose.runtime.CompositionLocalProvider(com.rostomusic.app.core.design.LocalReduceMotion provides false) {
                    LibrarySongCard(song, first = true, last = false, isCurrent = current, isPlaying = current, onClick = {}, onPlay = {}, onMenu = {})
                }
            }
        }
        repeat(3) {
            current = !current
            repeat(90) { rule.mainClock.advanceTimeByFrame() }
        }
    }
}

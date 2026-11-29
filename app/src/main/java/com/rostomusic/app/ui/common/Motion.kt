package com.rostomusic.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.rostomusic.app.core.design.LocalReduceMotion
import com.rostomusic.app.core.design.MotionVideoView
import com.rostomusic.app.data.apple.MotionVideo
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.LocalSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * An animated cover being looked up. [pending]: the answer is not known yet, so the still cover is
 * held back (the box shows its colour) rather than flashing before the animation.
 */
data class MotionState(val video: MotionVideo?, val pending: Boolean) {
    /** Whether the plain cover should be drawn: only when there is no animation to show. */
    val showStill: Boolean get() = video == null && !pending
}

/** How long the plain cover waits for an animation that may never come (offline, slow network). */
private const val WAIT_MS = 2500L

@Composable
private fun rememberMotion(key: String?, peek: () -> MotionVideo?, load: suspend () -> MotionVideo?): MotionState {
    val app = LocalApp.current
    val on = LocalSettings.current.motionArtwork && !LocalReduceMotion.current
    val saved = remember(key, on) { if (key == null || !on) null else peek() }
    val state by produceState(MotionState(saved, on && key != null && saved == null), key, on) {
        if (key == null || !on) { value = MotionState(null, false); return@produceState }
        val timer = launch { delay(WAIT_MS); if (value.pending) value = value.copy(pending = false) }
        val shown = load() ?: saved
        value = MotionState(shown, false)
        timer.cancel()
        // Shown once, saved on the phone: the next times (and offline) it plays from there.
        shown?.let { app.motion.saveSoon(it) }
    }
    return state
}

/** The animated cover of [song]'s album: the one saved on the phone at once, then the fresh answer. */
@Composable
fun rememberAlbumMotion(song: Song?): MotionState {
    val app = LocalApp.current
    val key = song?.takeIf { it.album.isNotBlank() }?.let { it.album + "|" + it.albumArtist.ifBlank { it.artist } }
    return rememberMotion(key, { song?.let { app.motion.peekAlbum(it) } }, { song?.let { app.motion.album(it) } })
}

/** The artist's moving portrait, the saved one at once, then the fresh answer. */
@Composable
fun rememberArtistMotion(name: String): MotionState {
    val app = LocalApp.current
    return rememberMotion(name.takeIf { it.isNotBlank() }, { app.motion.peekArtist(name) }, { app.motion.artist(name) })
}

/** The animation of [state], filling its box (nothing when there is none). */
@Composable
fun MotionLayer(state: MotionState, modifier: Modifier = Modifier.fillMaxSize(), followMusic: Boolean = false, limited: Boolean = false) {
    val app = LocalApp.current
    state.video?.let { MotionVideoView(it, app.motion.dataSource, modifier, followMusic, app.motion::mediaItem, limited) }
}

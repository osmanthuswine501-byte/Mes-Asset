package com.rostomusic.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Like `remember(key) { compute(key) }`, but later updates are computed off the main thread: the song list
 * changes after every track (play counts), and sorting the whole library there made the UI stutter.
 * The first value is computed right away so nothing pops in on the first frame; until a new value is
 * ready, the previous one stays on screen.
 */
@Composable
fun <K, T> rememberOffMain(key: K, compute: (K) -> T): T {
    val first = remember { key to compute(key) }
    val firstRun = remember { booleanArrayOf(true) }
    return produceState(first.second, key) {
        // Only the very first run may reuse the value computed above (a key can come back to it later).
        val reuse = firstRun[0] && key == first.first
        firstRun[0] = false
        if (!reuse) value = withContext(Dispatchers.Default) { compute(key) }
    }.value
}

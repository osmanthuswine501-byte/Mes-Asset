package com.rostomusic.app.core.design

import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import coil.compose.AsyncImage
import com.rostomusic.app.data.apple.MotionVideo

/**
 * At most two animated covers decode at once (the ones on screen); any other one shows Apple's still
 * of its first frame, which looks the same at rest.
 */
object MotionSlots {
    // Phones have few hardware video decoders: past them, covers never start and scrolling stutters.
    private const val MAX = 2
    private var used by mutableIntStateOf(0)

    /** Waits for a free slot, then keeps it until the caller is cancelled (its tile left the screen). */
    suspend fun hold(onAcquired: () -> Unit): Nothing {
        // Checked again after each wake-up: several tiles may wake for the same freed slot.
        while (used >= MAX) androidx.compose.runtime.snapshotFlow { used }.first { it < MAX }
        used++
        try {
            onAcquired()
            kotlinx.coroutines.awaitCancellation()
        } finally {
            used--
        }
    }
}

/**
 * An animated cover: [video] plays muted and on a loop, cropped to fill the box like the still cover
 * it covers. Apple's still of its first frame is drawn at once, so the plain cover never shows before
 * the animation and nothing jumps when the video starts. With [followMusic] (the player's cover only)
 * it pauses while the music is paused; everywhere else it keeps moving. It always stops while the app
 * is in the background. Decorative: screen readers skip it (the cover under it is described).
 */
@Composable
fun MotionVideoView(
    video: MotionVideo, source: DataSource.Factory, modifier: Modifier = Modifier, followMusic: Boolean = false,
    mediaItem: (MotionVideo) -> MediaItem = { MediaItem.fromUri(it.url) },
    /** Tiles and cards share two playing slots; banners and the player's cover always play. */
    limited: Boolean = false,
) {
    // A new video gets a new player and a new surface.
    androidx.compose.runtime.key(video.url) { MotionVideoPlayer(video, source, modifier, followMusic, mediaItem, limited) }
}

@OptIn(UnstableApi::class)
@Composable
private fun MotionVideoPlayer(video: MotionVideo, source: DataSource.Factory, modifier: Modifier, followMusic: Boolean, mediaItem: (MotionVideo) -> MediaItem, limited: Boolean) {
    val context = LocalContext.current
    val now = LocalNowPlaying.current
    // In the player, paused music pauses the cover; with nothing playing at all, it moves.
    val move = !followMusic || now.songId == null || now.playing
    var shown by remember(video.url) { mutableStateOf(false) }
    // Second try without the saved variant nor the size cap, when nothing showed after 8 s on screen in all
    // (counted across visits, see MotionHealth); a video that stalled once starts there.
    var plain by remember(video.url) { mutableStateOf(video.url in com.rostomusic.app.data.apple.MotionHealth.direct) }
    // Failed both ways: the still stays until the app starts again, and no decoder is taken.
    var gaveUp by remember(video.url) { mutableStateOf(video.url in com.rostomusic.app.data.apple.MotionHealth.broken) }
    val name = video.url.substringAfterLast('/').take(40)
    // Tiles and cards share [MotionSlots]; banners and the player's cover always play. A tile without a
    // slot keeps Apple's still of the first frame (looks the same at rest) and starts when one frees up.
    // Without that still (the user's own cover.mp4) there would be nothing to show, so it plays.
    val shared = limited && video.preview != null
    var slot by remember(video.url) { mutableStateOf(!shared) }
    // Stays in the composition while the tile shows, so the slot is held until it leaves (or the video gives up).
    if (shared && !gaveUp) LaunchedEffect(video.url) { MotionSlots.hold { slot = true } }
    BoxWithConstraints(modifier.clipToBounds().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        // Crop like ContentScale.Crop: the video covers the box and its overflow is clipped.
        val box = maxWidth / maxHeight
        val a = video.aspect.takeIf { it > 0f } ?: 1f
        val w = if (box > a) maxWidth else maxHeight * a
        val h = if (box > a) maxWidth / a else maxHeight
        if (video.preview != null) AsyncImage(video.preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (slot && !gaveUp) {
            val player = remember(video.url, plain) {
                val item = if (plain) MediaItem.fromUri(video.url) else mediaItem(video)
                val keys = item.localConfiguration?.streamKeys.orEmpty()
                // A file (the saved MP4, or the user's cover.mp4) is read as is, never copied into the stream cache.
                val file = item.localConfiguration?.uri?.scheme == "file"
                com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "Affichage $name" + when {
                    plain -> " (2e essai, direct Apple)"
                    file -> " (fichier MP4)"
                    keys.isNotEmpty() -> " (copie du téléphone, variante ${keys.first().streamIndex})"
                    else -> " (flux Apple)"
                })
                ExoPlayer.Builder(context)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(if (file) androidx.media3.datasource.DefaultDataSource.Factory(context) else source))
                    .build().apply {
                        // A picture, not a song: no sound, no audio focus, never touches the music session.
                        // A video not saved yet stays within the size of those saved ahead.
                        trackSelectionParameters = trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                            .apply { if (!plain) setMaxVideoSize(com.rostomusic.app.data.apple.MOTION_MAX_SIDE, com.rostomusic.app.data.apple.MOTION_MAX_SIDE) }
                            .setPreferredVideoMimeType(androidx.media3.common.MimeTypes.VIDEO_H264)
                            .build()
                        volume = 0f
                        repeatMode = Player.REPEAT_MODE_ONE
                        videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
                        addListener(object : Player.Listener {
                            override fun onRenderedFirstFrame() {
                                shown = true
                                com.rostomusic.app.data.apple.MotionHealth.waited.remove(if (plain) "${video.url}|plain" else video.url)
                                // Apple's stream played where the saved copy stalled: that copy gets redone.
                                if (plain && video.url in com.rostomusic.app.data.apple.MotionHealth.direct) com.rostomusic.app.data.apple.MotionHealth.badCopy.add(video.url)
                                com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "Lecture démarrée $name")
                            }
                            override fun onPlaybackStateChanged(state: Int) {
                                val label = when (state) { Player.STATE_BUFFERING -> "chargement"; Player.STATE_READY -> "prêt"; Player.STATE_ENDED -> "terminé"; else -> "arrêté" }
                                com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : $label")
                            }
                            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                                val f = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                                    ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
                                com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : " + (f?.let { "version ${it.width}×${it.height} ${it.codecs ?: ""} ${it.bitrate / 1000} kbit/s" } ?: "aucune version vidéo choisie"))
                            }
                            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "Erreur de lecture ${video.url.substringAfterLast('/').take(40)} : ${error.errorCodeName}")
                            }
                        })
                        addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
                            override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                                com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : décodeur $decoderName")
                            }
                            override fun onVideoCodecError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, videoCodecError: Exception) {
                                com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : erreur du décodeur ${videoCodecError.message ?: videoCodecError.javaClass.simpleName}")
                            }
                        })
                        setMediaItem(item)
                        prepare()
                    }
            }
            var foreground by remember { mutableStateOf(true) }
            val born = remember(player) { System.currentTimeMillis() }
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            DisposableEffect(player, lifecycle) {
                val observer = LifecycleEventObserver { _, e ->
                    when (e) {
                        Lifecycle.Event.ON_START -> foreground = true
                        Lifecycle.Event.ON_STOP -> foreground = false
                        else -> Unit
                    }
                }
                lifecycle.addObserver(observer)
                onDispose {
                    lifecycle.removeObserver(observer)
                    val gone = (System.currentTimeMillis() - born) / 1000
                    if (!shown && gone >= 1) com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : quitté après $gone s sans image")
                    player.release()
                }
            }
            LaunchedEffect(player, move, foreground) { player.playWhenReady = move && foreground }
            LaunchedEffect(player, move, foreground) {
                if (!move || !foreground) return@LaunchedEffect
                // The 8 s count on screen goes on where the last visit left it.
                val key = if (plain) "${video.url}|plain" else video.url
                val start = System.currentTimeMillis()
                try {
                    kotlinx.coroutines.delay((8_000 - (com.rostomusic.app.data.apple.MotionHealth.waited[key] ?: 0L)).coerceAtLeast(0L))
                    if (!shown) {
                        if (!plain) {
                            com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : rien après 8 s, nouvel essai")
                            com.rostomusic.app.data.apple.MotionHealth.direct.add(video.url)
                            plain = true
                        } else {
                            com.rostomusic.app.core.diag.DebugLog.log(com.rostomusic.app.core.diag.DebugLog.Cat.MOTION, "$name : rien non plus en direct, image fixe jusqu'au prochain lancement")
                            com.rostomusic.app.data.apple.MotionHealth.broken.add(video.url)
                            gaveUp = true
                        }
                    }
                } finally {
                    if (!shown) com.rostomusic.app.data.apple.MotionHealth.waited.merge(key, System.currentTimeMillis() - start, Long::plus)
                }
            }
            val alpha by animateFloatAsState(
                if (shown) 1f else 0f,
                // With the first-frame still under it, the video can appear at once; without one, it fades in.
                if (LocalReduceMotion.current || video.preview != null) snap() else MaterialTheme.motionScheme.slowEffectsSpec(),
                label = "motion",
            )
            AndroidView(
                factory = { TextureView(it).also { v -> player.setVideoTextureView(v) } },
                modifier = Modifier.requiredSize(w, h).graphicsLayer { this.alpha = alpha },
            )
        }
    }
}

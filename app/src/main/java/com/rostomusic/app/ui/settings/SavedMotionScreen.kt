package com.rostomusic.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.rostomusic.app.R
import com.rostomusic.app.core.design.EmptyState
import com.rostomusic.app.core.design.MotionVideoView
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.TopBar
import com.rostomusic.app.data.apple.MotionPrefetcher
import com.rostomusic.app.data.repo.CollectionType
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.LocalBottomInset
import com.rostomusic.app.ui.Routes
import com.rostomusic.app.ui.go

/** What the background download saved: album animations, artist banners, pictures. */
@Composable
fun SavedMotionScreen(nav: NavController) {
    val app = LocalApp.current
    val saved by app.motionPrefetch.saved.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val albums = saved.filter { !it.artist && it.preview != null }
    val artists = saved.filter { it.artist && it.preview != null }
    val pictures = saved.flatMap { listOfNotNull(it.preview, it.photo) }.distinct()
    Column(Modifier.fillMaxSize().background(Rosto.colors.background)) {
        TopBar(stringResource(R.string.motion_saved_title), onBack = { nav.popBackStack() })
        PrimaryTabRow(selectedTabIndex = tab, containerColor = Rosto.colors.background) {
            listOf(
                stringResource(R.string.motion_saved_albums, albums.size),
                stringResource(R.string.motion_saved_artists, artists.size),
                stringResource(R.string.motion_saved_pictures, pictures.size),
            ).forEachIndexed { i, label ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label, maxLines = 1) })
            }
        }
        val empty = when (tab) { 0 -> albums.isEmpty(); 1 -> artists.isEmpty(); else -> pictures.isEmpty() }
        if (empty) {
            Box(Modifier.fillMaxSize().padding(Space.screen)) {
                EmptyState(R.drawable.ic_ms_animated_images, stringResource(R.string.motion_saved_empty), stringResource(R.string.motion_dl_idle))
            }
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (tab == 2) 104.dp else 152.dp),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, top = Space.x4, bottom = LocalBottomInset.current + Space.x4),
            horizontalArrangement = Arrangement.spacedBy(Space.x3),
            verticalArrangement = Arrangement.spacedBy(Space.x4),
        ) {
            if (tab == 2) items(pictures, key = { it }) { url ->
                AsyncImage(url, null, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)).background(Rosto.colors.card), contentScale = ContentScale.Crop)
            } else items(if (tab == 0) albums else artists, key = { "${it.artist}|${it.name}|${it.sub}" }) { item ->
                SavedTile(item) {
                    if (item.artist) nav.go(Routes.collection(CollectionType.ARTIST, item.name))
                    else nav.go(Routes.collection(CollectionType.ALBUM, item.albumId.toString()))
                }
            }
        }
    }
}

/** A saved animation: its first frame, played on tap; name and size below; the name opens its page. */
@Composable
private fun SavedTile(item: MotionPrefetcher.Saved, onOpen: () -> Unit) {
    val app = LocalApp.current
    val c = Rosto.colors
    var playing by rememberSaveable(item.name, item.sub) { mutableStateOf(false) }
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(if (item.artist) 1f else 0.75f).clip(RoundedCornerShape(16.dp)).background(c.card)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.motion_saved_play)) { playing = !playing },
        ) {
            AsyncImage(item.preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (playing) {
                val video = app.motion.savedVideo(item)
                if (video != null) MotionVideoView(video, app.motion.dataSource, Modifier.fillMaxSize(), mediaItem = app.motion::mediaItem, limited = true)
            }
        }
        Text(
            item.name, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Space.x2).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onOpen),
        )
        val size = stringResource(R.string.size_mb, (item.bytes shr 20).toInt())
        Text(listOf(item.sub, size).filter { it.isNotEmpty() }.joinToString(" · "), style = Rosto.type.label, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

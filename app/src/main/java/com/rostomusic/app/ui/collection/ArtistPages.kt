package com.rostomusic.app.ui.collection

import androidx.compose.foundation.layout.padding
import com.rostomusic.app.ui.go
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.rostomusic.app.R
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.TopBar
import com.rostomusic.app.core.design.coverKey
import com.rostomusic.app.core.design.formatDuration
import com.rostomusic.app.data.repo.CollectionType
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.LocalBottomInset
import com.rostomusic.app.ui.Routes
import com.rostomusic.app.ui.SongMenu
import com.rostomusic.app.ui.common.MediaTile

/** "Classement des morceaux" in full: every song of the artist, best ranked first. */
@Composable
fun ArtistSongsPage(nav: NavController, vm: CollectionViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val app = LocalApp.current
    val ranked by vm.ranked.collectAsStateWithLifecycle()
    val state by app.playerState.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(Rosto.colors.background)) {
        TopBar(stringResource(R.string.top_songs), onBack = { nav.popBackStack() })
        LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomInset.current + Space.x4)) {
            itemsIndexed(ranked, key = { _, r -> r.song.id }) { i, row ->
                val s = row.song
                com.rostomusic.app.ui.library.LibrarySongCard(
                    s, first = i == 0, last = i == ranked.lastIndex,
                    isCurrent = state.song?.id == s.id, isPlaying = state.isPlaying,
                    onClick = { app.play(ranked.map { it.song }, i) }, onPlay = { app.play(ranked.map { it.song }, i) },
                    onMenu = { app.songMenu.value = SongMenu(s) },
                    modifier = Modifier.padding(bottom = 2.dp), showDate = false, detail = formatDuration(s.duration),
                )
            }
        }
    }
}

/** Every album of the artist, in a grid. */
@Composable
fun ArtistAlbumsPage(nav: NavController, vm: CollectionViewModel = androidx.hilt.navigation.compose.hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    // Sorted once per album list, not on every recomposition.
    val sortedAlbums = remember(ui.albums) { ui.albums.sortedByDescending { it.year } }
    Column(Modifier.fillMaxSize().background(Rosto.colors.background)) {
        TopBar(stringResource(R.string.tab_albums), onBack = { nav.popBackStack() })
        LazyVerticalGrid(
            columns = GridCells.Adaptive(152.dp),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = LocalBottomInset.current + Space.x4),
            horizontalArrangement = Arrangement.spacedBy(Space.x3),
            verticalArrangement = Arrangement.spacedBy(Space.x3),
        ) {
            items(sortedAlbums, key = { it.id }) { a ->
                MediaTile(
                    a.id, a.title, a.title.ifEmpty { stringResource(R.string.unknown_album) }, if (a.year > 0) a.year.toString() else "",
                    onClick = { nav.go(Routes.collection(CollectionType.ALBUM, a.id.toString())) }, width = null,
                    sharedKey = coverKey(CollectionType.ALBUM, a.id.toString()),
                    motionSong = ui.songs.firstOrNull { it.albumId == a.id },
                )
            }
        }
    }
}

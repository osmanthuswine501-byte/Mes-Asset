package com.rostomusic.app.ui.library

import com.rostomusic.app.ui.common.rememberOffMain
import com.rostomusic.app.ui.go
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.rostomusic.app.R
import com.rostomusic.app.core.design.Badge
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.stagger
import com.rostomusic.app.core.design.sharedCover
import com.rostomusic.app.core.design.EmptyState
import com.rostomusic.app.core.design.Pill
import com.rostomusic.app.core.design.PrimaryButton
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.IconBtn
import com.rostomusic.app.core.design.ScreenTitle
import com.rostomusic.app.core.design.SecondaryButton
import com.rostomusic.app.core.design.SkeletonRows
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.core.design.songSubtitle
import com.rostomusic.app.data.db.Song
import com.rostomusic.app.data.repo.Album
import com.rostomusic.app.data.repo.BackupManager
import com.rostomusic.app.data.repo.CollectionType
import com.rostomusic.app.data.repo.LibraryRepository
import com.rostomusic.app.ui.LocalApp
import com.rostomusic.app.ui.LocalBottomInset
import com.rostomusic.app.ui.LocalSettings
import com.rostomusic.app.ui.Routes
import com.rostomusic.app.ui.SongMenu
import com.rostomusic.app.ui.UiMessage
import com.rostomusic.app.ui.common.MediaTile
import com.rostomusic.app.ui.common.TextInputDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class SongSort(val label: Int) {
    TITLE(R.string.sort_title), ARTIST(R.string.sort_artist), ALBUM(R.string.sort_album), ADDED(R.string.sort_added), DURATION(R.string.sort_duration)
}

enum class AlbumSort(val label: Int) {
    TITLE(R.string.sort_title), ARTIST(R.string.sort_artist), YEAR(R.string.sort_year), COUNT(R.string.sort_count), ADDED(R.string.sort_added)
}

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val backup: BackupManager,
) : ViewModel() {
    val songSort = MutableStateFlow(SongSort.TITLE)
    val albumSort = MutableStateFlow(AlbumSort.TITLE)
    val favoritesOnly = MutableStateFlow(false)
    val songDescending = MutableStateFlow(false)
    val albumDescending = MutableStateFlow(false)
    val includeSingles = MutableStateFlow(true)
    val albumsGrid = MutableStateFlow(false)
    /** Only the albums marked as favourite. */
    val albumFavoritesOnly = MutableStateFlow(false)
    val songsGrid = MutableStateFlow(false)
    /** Genre picked in the sort sheet; null shows every genre. */
    val genre = MutableStateFlow<String?>(null)
    val genres: StateFlow<List<String>> = library.genres.map { list -> list.map { it.name }.filter { it.isNotBlank() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)

    private data class SongFilter(val sort: SongSort, val fav: Boolean, val desc: Boolean, val genre: String?)
    private data class AlbumFilter(val sort: AlbumSort, val desc: Boolean, val singles: Boolean, val genre: String?)

    val songs: StateFlow<List<Song>> = combine(
        library.songs,
        combine(songSort, favoritesOnly, songDescending, genre) { a, b, c, d -> SongFilter(a, b, c, d) },
    ) { list, f ->
        var base = if (f.fav) list.filter { it.favorite } else list
        if (f.genre != null) base = base.filter { it.genre.equals(f.genre, ignoreCase = true) }
        val sorted = when (f.sort) {
            SongSort.TITLE -> base.sortedBy { it.title.lowercase() }
            SongSort.ARTIST -> base.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            SongSort.ALBUM -> base.sortedWith(compareBy({ it.album.lowercase() }, { it.disc }, { it.track }))
            SongSort.ADDED -> base.sortedByDescending { it.dateAdded }
            SongSort.DURATION -> base.sortedByDescending { it.duration }
        }
        if (f.desc) sorted.asReversed() else sorted
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val albums: StateFlow<List<Album>> = combine(
        library.albums,
        library.songs,
        combine(albumSort, albumDescending, includeSingles, genre) { a, b, c, d -> AlbumFilter(a, b, c, d) },
        combine(albumFavoritesOnly, library.favoriteAlbums) { on, ids -> if (on) ids else null },
    ) { list, songs, f, favIds ->
        var base = if (f.singles) list else list.filter { it.songCount > 1 }
        if (favIds != null) base = base.filter { it.id in favIds }
        if (f.genre != null) {
            val ids = songs.filter { it.genre.equals(f.genre, ignoreCase = true) }.mapTo(HashSet()) { it.albumId }
            base = base.filter { it.id in ids }
        }
        val sorted = when (f.sort) {
            AlbumSort.TITLE -> base
            AlbumSort.ARTIST -> base.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            AlbumSort.YEAR -> base.sortedByDescending { it.year }
            AlbumSort.COUNT -> base.sortedByDescending { it.songCount }
            AlbumSort.ADDED -> base.sortedByDescending { it.dateAdded }
        }
        if (f.desc) sorted.asReversed() else sorted
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun importPlaylist(uri: android.net.Uri, name: String) {
        viewModelScope.launch {
            backup.importPlaylist(uri, name).fold(
                onSuccess = { (matched, total) ->
                    messages.emit(if (matched == 0) UiMessage(R.string.msg_import_none) else UiMessage(R.string.msg_import_done, listOf(matched, total)))
                },
                onFailure = { messages.emit(UiMessage(R.string.msg_import_failed)) },
            )
        }
    }
}

/**
 * The Bibliothèque tab: title with the folders switch, a contained search bar, then primary tabs
 * (Titres, Albums with their counts, Artistes, Playlists). The folder button swaps the tabs for the folders.
 */
@Composable
fun LibraryScreen(nav: NavController, initialTab: Int) {
    val app = LocalApp.current
    val c = Rosto.colors
    val vm: LibraryViewModel = hiltViewModel()
    val loaded by app.library.loaded.collectAsStateWithLifecycle()
    val allSongs by app.library.songs.collectAsStateWithLifecycle()
    val allAlbums by app.library.albums.collectAsStateWithLifecycle()
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var folders by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.messages.collect { app.messages.emit(it) } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = Space.screen, end = Space.x2, top = Space.x2), verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(stringResource(R.string.nav_library), Modifier.weight(1f))
            IconBtn(
                if (folders) R.drawable.ic_folder_open else R.drawable.ic_folder, stringResource(R.string.tab_folders),
                { folders = !folders }, tint = c.textPrimary, iconSize = 24.dp, toggled = folders,
            )
        }
        Spacer(Modifier.height(Space.x3))
        LibrarySearchBar(nav)
        Spacer(Modifier.height(Space.x2))
        if (!loaded) {
            SkeletonRows()
            return@Column
        }
        if (folders) {
            FoldersTab(nav)
            return@Column
        }
        val labels = listOf(
            stringResource(R.string.tab_songs) + "  " + allSongs.size,
            stringResource(R.string.nav_albums) + "  " + allAlbums.size,
            stringResource(R.string.nav_artists),
            stringResource(R.string.tab_playlists),
        )
        androidx.compose.material3.PrimaryScrollableTabRow(
            selectedTabIndex = tab,
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = c.textPrimary,
            edgePadding = Space.screen,
        ) {
            labels.forEachIndexed { i, label ->
                androidx.compose.material3.Tab(
                    selected = tab == i,
                    onClick = { tab = i },
                    text = { Text(label, style = if (tab == i) androidx.compose.material3.MaterialTheme.typography.labelLargeEmphasized else Rosto.type.label, maxLines = 1) },
                    selectedContentColor = c.accentText,
                    unselectedContentColor = c.textSecondary,
                )
            }
        }
        when (tab) {
            0 -> SongsTab(vm)
            1 -> AlbumsTab(vm, nav)
            2 -> ArtistsTab(nav)
            else -> PlaylistsTab(vm, nav)
        }
    }
}

@Composable
internal fun SongsTab(vm: LibraryViewModel) {
    val app = LocalApp.current
    val songs by vm.songs.collectAsStateWithLifecycle()
    val sort by vm.songSort.collectAsStateWithLifecycle()
    val favOnly by vm.favoritesOnly.collectAsStateWithLifecycle()
    val desc by vm.songDescending.collectAsStateWithLifecycle()
    val genre by vm.genre.collectAsStateWithLifecycle()
    val genres by vm.genres.collectAsStateWithLifecycle()
    val grid by vm.songsGrid.collectAsStateWithLifecycle()
    val state by app.playerState.collectAsStateWithLifecycle()
    val revealOpen = com.rostomusic.app.core.design.rememberRevealOpen()
    var sorting by remember { mutableStateOf(false) }
    // Sorted by date added, the songs are grouped by month; otherwise they form one group.
    val groups = remember(songs, sort) {
        val indexed = songs.withIndex().toList()
        if (sort == SongSort.ADDED) indexed.groupBy { monthLabel(it.value.dateAdded) }.toList() else listOf("" to indexed)
    }
    fun play(i: Int, s: Song) { if (state.song?.id == s.id) app.player.toggle() else app.play(songs, i) }
    val toolbar: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { edge ->
        LibraryToolbar(
            edge = edge,
            count = pluralStringResource(R.plurals.songs_count, songs.size, songs.size),
            sortLabel = genre ?: stringResource(sort.label), descending = desc, onSort = { sorting = true },
            onShuffle = { app.shuffle(songs) }, grid = grid, onGrid = { vm.songsGrid.value = it },
            filterLabel = stringResource(R.string.favorites), filterOn = favOnly, onFilter = { vm.favoritesOnly.value = it },
        )
    }
    val empty: @Composable () -> Unit = {
        EmptyState(
            R.drawable.ic_music,
            stringResource(if (favOnly) R.string.empty_favorites_title else R.string.empty_library_title),
            stringResource(if (favOnly) R.string.empty_favorites_body else R.string.empty_library_body),
        )
    }

    // Quality only shows on the rows when the songs differ in it.
    val qualityVaries = com.rostomusic.app.core.design.qualityVaries(songs)
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = LocalBottomInset.current + Space.x4),
            horizontalArrangement = Arrangement.spacedBy(Space.x2),
            verticalArrangement = Arrangement.spacedBy(Space.x4),
        ) {
            item(key = "toolbar", span = { GridItemSpan(maxLineSpan) }) { toolbar(0.dp) }
            if (songs.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { empty() }
            for ((month, list) in groups) {
                if (month.isNotEmpty()) item(key = "m$month", span = { GridItemSpan(maxLineSpan) }) { MonthHeader(month, 0.dp) }
                items(list, key = { it.value.id }) { (i, s) ->
                    LibrarySongTile(s, state.song?.id == s.id, state.isPlaying, onClick = { app.play(songs, i) }, onPlay = { play(i, s) })
                }
            }
        }
    } else {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalBottomInset.current + Space.x4),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(key = "toolbar") { toolbar(Space.screen) }
            if (songs.isEmpty()) item(key = "empty") { empty() }
            for ((month, list) in groups) {
                if (month.isNotEmpty()) item(key = "m$month") { MonthHeader(month) }
                itemsIndexed(list, key = { _, e -> e.value.id }) { j, (i, s) ->
                    val favLabel = stringResource(if (s.favorite) R.string.remove_favorite else R.string.add_favorite)
                    // Swipe right shows the heart; the user taps it.
                    com.rostomusic.app.core.design.SwipeReveal(
                        s.id, revealOpen, Modifier.animateItem().padding(horizontal = Space.screen),
                        start = com.rostomusic.app.core.design.RevealAction(
                            if (s.favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart, favLabel, { app.toggleFavorite(s) }, active = s.favorite,
                        ),
                    ) {
                        LibrarySongCard(
                            s, first = j == 0, last = j == list.lastIndex, showQuality = qualityVaries,
                            // The date added only when the list is sorted by it (under its month header).
                            showDate = month.isNotEmpty(),
                            isCurrent = state.song?.id == s.id, isPlaying = state.isPlaying,
                            onClick = { play(i, s) }, onPlay = { play(i, s) },
                            onMenu = { app.songMenu.value = SongMenu(s) },
                            modifier = Modifier.semantics { customActions = listOf(CustomAccessibilityAction(favLabel) { app.toggleFavorite(s); true }) },
                            inset = false,
                        )
                    }
                }
            }
        }
    }
    if (sorting) {
        SortSheet(
            section = stringResource(R.string.nav_songs),
            options = SongSort.entries.map { stringResource(it.label) },
            selected = sort.ordinal, onSelect = { vm.songSort.value = SongSort.entries[it] },
            descending = desc, onDescending = { vm.songDescending.value = it },
            switchTitle = stringResource(R.string.favorites_only), switchHint = stringResource(R.string.favorites_only_hint),
            switchOn = favOnly, onSwitch = { vm.favoritesOnly.value = it },
            genres = genres, genre = genre, onGenre = { vm.genre.value = it },
            onDismiss = { sorting = false },
        )
    }
}

@Composable
internal fun AlbumsTab(vm: LibraryViewModel, nav: NavController) {
    val app = LocalApp.current
    val c = Rosto.colors
    val albums by vm.albums.collectAsStateWithLifecycle()
    val sort by vm.albumSort.collectAsStateWithLifecycle()
    val desc by vm.albumDescending.collectAsStateWithLifecycle()
    val singles by vm.includeSingles.collectAsStateWithLifecycle()
    val grid by vm.albumsGrid.collectAsStateWithLifecycle()
    val favAlbums by vm.albumFavoritesOnly.collectAsStateWithLifecycle()
    val genre by vm.genre.collectAsStateWithLifecycle()
    val favoriteIds by app.library.favoriteAlbums.collectAsStateWithLifecycle()
    val revealOpen = com.rostomusic.app.core.design.rememberRevealOpen()
    val addFav = stringResource(R.string.add_favorite)
    val removeFav = stringResource(R.string.remove_favorite)
    fun favAction(a: Album) = com.rostomusic.app.core.design.RevealAction(
        if (a.id in favoriteIds) R.drawable.ic_heart_filled else R.drawable.ic_heart,
        if (a.id in favoriteIds) removeFav else addFav,
        { app.toggleAlbumFavorite(a.id) }, active = a.id in favoriteIds,
    )
    val genres by vm.genres.collectAsStateWithLifecycle()
    val songs by app.library.songs.collectAsStateWithLifecycle()
    var sorting by remember { mutableStateOf(false) }
    val stagger = com.rostomusic.app.core.design.rememberStagger()
    val unknownArtist = stringResource(R.string.unknown_artist)
    val unknownAlbum = stringResource(R.string.unknown_album)
    fun open(a: Album) = nav.go(Routes.collection(CollectionType.ALBUM, a.id.toString()))
    val shuffleAll = {
        val ids = albums.mapTo(HashSet()) { it.id }
        app.shuffle(songs.filter { it.albumId in ids })
    }
    val bar: @Composable () -> Unit = {
        LibraryToolbar(
            count = pluralStringResource(R.plurals.albums_count, albums.size, albums.size),
            sortLabel = genre ?: stringResource(sort.label), descending = desc, onSort = { sorting = true },
            onShuffle = shuffleAll, grid = grid, onGrid = { vm.albumsGrid.value = it },
            filterLabel = stringResource(R.string.singles), filterOn = singles, onFilter = { vm.includeSingles.value = it },
            secondFilterLabel = stringResource(R.string.favorites), secondFilterOn = favAlbums, onSecondFilter = { vm.albumFavoritesOnly.value = it },
        )
    }
    val empty: @Composable () -> Unit = {
        EmptyState(R.drawable.ic_disc_3, stringResource(R.string.empty_library_title), stringResource(R.string.empty_library_body))
    }

    if (grid) Column(Modifier.fillMaxSize()) {
        bar()
        LazyVerticalGrid(
            // Three columns: album cards about the size of the home screen cards.
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = LocalBottomInset.current + Space.x4),
            horizontalArrangement = Arrangement.spacedBy(Space.x2),
            verticalArrangement = Arrangement.spacedBy(Space.x2),
        ) {
            if (albums.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { empty() }
            itemsIndexed(albums, key = { _, a -> a.id }) { i, a ->
                // Album card in the colours of its cover (picture melting into the card).
                // Swipe right shows the heart (the user taps it), as in the Material card demo.
                com.rostomusic.app.core.design.SwipeReveal(a.id, revealOpen, Modifier.stagger(stagger, i), start = favAction(a), stripWidth = 56.dp, corner = 12.dp) {
                    com.rostomusic.app.core.design.ToneCard(
                        Song.albumArtUri(a.id), a.title.ifEmpty { unknownAlbum }, a.artist.ifEmpty { unknownArtist },
                        onClick = { open(a) },
                        modifier = Modifier.sharedCover(com.rostomusic.app.core.design.coverKey(CollectionType.ALBUM, a.id.toString()))
                            .semantics { customActions = listOf(CustomAccessibilityAction(favAction(a).label) { app.toggleAlbumFavorite(a.id); true }) },
                        // Three narrow columns: the artist alone, a song count there was always cut off.
                    ) { m -> CoverArt(a.id, a.title, m, 0.dp) }
                }
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomInset.current + Space.x4)) {
            item(key = "sort") { bar() }
            if (albums.isEmpty()) item { empty() }
            itemsIndexed(albums, key = { _, a -> a.id }) { i, a ->
              com.rostomusic.app.core.design.SwipeReveal(a.id, revealOpen, Modifier.stagger(stagger, i), start = favAction(a)) {
                Row(
                    Modifier.fillMaxWidth().background(c.background).clickable(role = Role.Button) { open(a) }.heightIn(min = 80.dp).padding(horizontal = Space.screen)
                        .semantics { customActions = listOf(CustomAccessibilityAction(favAction(a).label) { app.toggleAlbumFavorite(a.id); true }) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CoverArt(
                        a.id, a.title,
                        Modifier.sharedCover(com.rostomusic.app.core.design.coverKey(CollectionType.ALBUM, a.id.toString())).size(com.rostomusic.app.core.design.CoverSize.l),
                        Radius.cover,
                    )
                    Spacer(Modifier.width(Space.x4))
                    Column(Modifier.weight(1f)) {
                        Text(a.title.ifEmpty { unknownAlbum }, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (a.year > 0) "${a.artist.ifEmpty { unknownArtist }} · ${a.year}" else a.artist.ifEmpty { unknownArtist },
                            style = Rosto.type.label, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
              }
            }
        }
    }
    if (sorting) {
        SortSheet(
            section = stringResource(R.string.nav_albums),
            options = AlbumSort.entries.map { stringResource(it.label) },
            selected = sort.ordinal, onSelect = { vm.albumSort.value = AlbumSort.entries[it] },
            descending = desc, onDescending = { vm.albumDescending.value = it },
            switchTitle = stringResource(R.string.include_singles), switchHint = stringResource(R.string.include_singles_hint),
            switchOn = singles, onSwitch = { vm.includeSingles.value = it },
            genres = genres, genre = genre, onGenre = { vm.genre.value = it },
            onDismiss = { sorting = false },
        )
    }
}

@Composable
private fun ListRow(title: String, subtitle: String, onClick: () -> Unit, leading: @Composable () -> Unit) {
    val c = Rosto.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = Space.screen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Spacer(Modifier.width(Space.x3))
        Column(Modifier.weight(1f)) {
            Text(title, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = Rosto.type.label, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        RIcon(R.drawable.ic_chevron_right, null, tint = c.textMuted, size = 18.dp)
    }
}

/** A line of the Bibliothèque under the blocks: picture, name, count and chevron, with a thin divider (Deezer style). */
@Composable
private fun LibRow(title: String, count: String, onClick: () -> Unit, leading: @Composable () -> Unit) {
    val c = Rosto.colors
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = Space.screen)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 76.dp), verticalAlignment = Alignment.CenterVertically) {
            leading()
            Spacer(Modifier.width(Space.x4))
            Text(title, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (count.isNotEmpty()) Text(count, style = Rosto.type.label, color = c.textMuted)
            RIcon(R.drawable.ic_chevron_right, null, tint = c.textPrimary, size = 22.dp)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
    }
}

@Composable
private fun IconTile(icon: Int) {
    val c = Rosto.colors
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(Radius.image)).background(c.card), contentAlignment = Alignment.Center) {
        RIcon(icon, null, tint = c.textSecondary, size = 22.dp)
    }
}

@Composable
internal fun ArtistsTab(nav: NavController) {
    val app = LocalApp.current
    val c = Rosto.colors
    val artists by app.library.artists.collectAsStateWithLifecycle()
    val songs by app.library.songs.collectAsStateWithLifecycle()
    val byArtist = remember(songs) { songs.flatMap { s -> com.rostomusic.app.domain.ArtistNames.split(s.artist).map { it.lowercase() to s } }.groupBy({ it.first }, { it.second }) }
    val stagger = com.rostomusic.app.core.design.rememberStagger()
    val photos by app.artistPhotos.collectAsStateWithLifecycle()
    val online = LocalSettings.current.artistInfoOnline
    val cookie = com.rostomusic.app.core.design.cookie9()
    // Artists as bento cards: the artist's photo (Deezer, fetched in the background) when there is one,
    // else the square picture of one of their own songs, then the name and the counts.
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Space.screen, end = Space.screen, bottom = LocalBottomInset.current + Space.x4),
        horizontalArrangement = Arrangement.spacedBy(Space.x3),
        verticalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        if (artists.isEmpty()) item(span = { GridItemSpan(2) }) {
            EmptyState(R.drawable.ic_user_round, stringResource(R.string.empty_library_title), stringResource(R.string.empty_library_body))
        }
        itemsIndexed(artists, key = { _, a -> a.name }) { i, a ->
            val song = byArtist[a.name.lowercase()]?.firstOrNull()
            Column(
                Modifier.stagger(stagger, i).clickable(role = Role.Button) { nav.go(Routes.collection(CollectionType.ARTIST, a.name)) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val pic = Modifier.sharedCover(com.rostomusic.app.core.design.coverKey(CollectionType.ARTIST, a.name)).fillMaxWidth().aspectRatio(1f).clip(cookie).background(c.surfaceAlt)
                val photo = if (online) photos[a.name]?.takeIf { it.isNotEmpty() } else null
                if (photo != null) com.rostomusic.app.core.design.BannerImage(photo, pic)
                else if (song != null) CoverArt(song, pic, radius = 0.dp) else CoverArt(-1, a.name, pic, radius = 0.dp)
                Spacer(Modifier.height(Space.x2))
                Text(
                    a.name.ifEmpty { stringResource(R.string.unknown_artist) },
                    style = Rosto.type.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = c.textPrimary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Space.x2))
            }
        }
    }
}

@Composable
private fun GenresTab(nav: NavController) {
    val app = LocalApp.current
    val genres by app.library.genres.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomInset.current + Space.x4)) {
        if (genres.isEmpty()) item { EmptyState(R.drawable.ic_tag, stringResource(R.string.empty_genres_title), stringResource(R.string.empty_genres_body)) }
        items(genres, key = { it.name }) { g ->
            Row(
                Modifier.fillMaxWidth().clickable { nav.go(Routes.collection(CollectionType.GENRE, g.name)) }.heightIn(min = 56.dp).padding(horizontal = Space.screen),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Badge(g.name, hueSeed = g.name)
                Spacer(Modifier.weight(1f))
                Text(pluralStringResource(R.plurals.songs_count, g.songCount, g.songCount), style = Rosto.type.label, color = Rosto.colors.textSecondary)
                Spacer(Modifier.width(Space.x2))
                RIcon(R.drawable.ic_chevron_right, null, tint = Rosto.colors.textMuted, size = 18.dp)
            }
        }
    }
}

@Composable
private fun FoldersTab(nav: NavController) {
    val app = LocalApp.current
    val folders by app.library.folders.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomInset.current + Space.x4)) {
        if (folders.isEmpty()) item { EmptyState(R.drawable.ic_folder, stringResource(R.string.empty_library_title), stringResource(R.string.empty_library_body)) }
        items(folders, key = { it.path }) { f ->
            ListRow(
                f.name,
                pluralStringResource(R.plurals.songs_count, f.songCount, f.songCount) + " · " + f.path.substringBeforeLast('/'),
                onClick = { nav.go(Routes.collection(CollectionType.FOLDER, f.path)) },
            ) { IconTile(R.drawable.ic_folder) }
        }
    }
}

@Composable
private fun PlaylistsTab(vm: LibraryViewModel, nav: NavController) {
    val app = LocalApp.current
    val c = Rosto.colors
    val settings = LocalSettings.current
    val playlists by app.library.playlists.collectAsStateWithLifecycle()
    val songs by app.library.songs.collectAsStateWithLifecycle()
    val state by app.playerState.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val importName = stringResource(R.string.imported_playlist)
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importPlaylist(uri, importName)
    }
    val favorites = rememberOffMain(songs) { s -> s.filter { it.favorite }.sortedByDescending { it.lastPlayed } }
    val mostPlayed = rememberOffMain(songs) { s -> s.filter { it.playCount > 0 }.sortedByDescending { it.playCount } }
    val recentAdded = rememberOffMain(songs) { s -> s.sortedByDescending { it.dateAdded } }
    val blocks = listOf(
        Triple(R.drawable.ic_heart_filled to R.string.favorites, CollectionType.FAVORITES, favorites),
        Triple(R.drawable.ic_trending_up to R.string.section_most_played, CollectionType.MOST_PLAYED, mostPlayed),
        Triple(R.drawable.ic_clock to R.string.section_recently_added, CollectionType.RECENT_ADDED, recentAdded),
    )
    val smart = listOf(
        Triple(R.drawable.ic_history, R.string.section_recently_played, CollectionType.RECENT_PLAYED),
        Triple(R.drawable.ic_eye_off, R.string.never_played, CollectionType.NEVER_PLAYED),
        Triple(R.drawable.ic_shuffle, R.string.daily_mix, CollectionType.DAILY_MIX),
    )
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomInset.current + Space.x4),
        verticalArrangement = Arrangement.spacedBy(Space.x3),
    ) {
        // Favourites, most played and recently added as bento blocks, three songs each.
        items(blocks, key = { it.second }) { (head, type, list) ->
            val (icon, label) = head
            Column(Modifier.padding(horizontal = Space.screen).fillMaxWidth().clip(RoundedCornerShape(Radius.tile)).background(c.card).padding(vertical = Space.x2)) {
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { nav.go(Routes.collection(type)) }
                        .heightIn(min = Space.touch).padding(horizontal = Space.x4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RIcon(icon, null, tint = c.textPrimary, size = 22.dp)
                    Spacer(Modifier.width(Space.x2))
                    Text(stringResource(label), style = Rosto.type.heading, color = c.textPrimary, modifier = Modifier.weight(1f))
                    Text(list.size.toString(), style = Rosto.type.label, color = c.textMuted)
                    RIcon(R.drawable.ic_chevron_right, null, tint = c.textPrimary, size = 22.dp)
                }
                if (list.isEmpty()) {
                    Text(stringResource(R.string.library_block_empty), style = Rosto.type.label, color = c.textMuted, modifier = Modifier.padding(horizontal = Space.x4, vertical = Space.x2))
                }
                val shown = list.take(3)
                shown.forEachIndexed { i, s ->
                    LibrarySongCard(
                        s, first = i == 0, last = i == shown.lastIndex,
                        isCurrent = state.song?.id == s.id, isPlaying = state.isPlaying,
                        onClick = { app.play(list, i) }, onPlay = { app.play(list, i) }, onMenu = { app.songMenu.value = SongMenu(s) },
                        modifier = Modifier.padding(start = Space.x2, end = Space.x2, bottom = 2.dp), inset = false, showDate = false,
                        detail = com.rostomusic.app.core.design.formatDuration(s.duration),
                    )
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.screen, vertical = Space.x2), horizontalArrangement = Arrangement.spacedBy(Space.x3)) {
                PrimaryButton(stringResource(R.string.new_playlist), { creating = true }, Modifier.weight(1f), icon = R.drawable.ic_plus)
                SecondaryButton(stringResource(R.string.import_m3u), { importer.launch(arrayOf("*/*")) }, Modifier.weight(1f), icon = R.drawable.ic_file_down)
            }
        }
        item {
            Column {
                smart.forEach { (icon, label, type) ->
                    LibRow(stringResource(label), "", onClick = { nav.go(Routes.collection(type)) }) { IconTile(icon) }
                }
                playlists.forEach { p ->
                    val first = remember(p) { app.library.songsOf(p.songIds.take(1)).firstOrNull() }
                    LibRow(p.name, p.entries.size.toString(), onClick = { nav.go(Routes.collection(CollectionType.PLAYLIST, p.id.toString())) }) {
                        val m = Modifier.sharedCover(com.rostomusic.app.core.design.coverKey(CollectionType.PLAYLIST, p.id.toString())).size(com.rostomusic.app.core.design.CoverSize.m)
                        if (first != null) CoverArt(first, m) else IconTile(R.drawable.ic_list_music)
                    }
                }
            }
        }
    }
    if (creating) {
        TextInputDialog(
            title = stringResource(R.string.new_playlist),
            placeholder = stringResource(R.string.playlist_name),
            confirmLabel = stringResource(R.string.create),
            onDismiss = { creating = false },
            onConfirm = {
                app.createPlaylist(it, emptyList())
                creating = false
            },
        )
    }
}

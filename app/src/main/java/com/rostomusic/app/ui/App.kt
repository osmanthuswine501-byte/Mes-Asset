package com.rostomusic.app.ui

import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.rostomusic.app.core.design.LocalNavScope
import com.rostomusic.app.core.design.LocalReduceMotion
import com.rostomusic.app.core.design.LocalSharedScope
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.RostoTheme
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.ui.collection.CollectionScreen
import com.rostomusic.app.ui.common.PlaylistPickerSheet
import com.rostomusic.app.ui.common.SongMenuSheet
import com.rostomusic.app.ui.equalizer.EqualizerScreen
import com.rostomusic.app.ui.home.HomeScreen
import com.rostomusic.app.ui.info.SongInfoScreen
import com.rostomusic.app.ui.library.LibraryScreen
import com.rostomusic.app.ui.lyrics.LyricsEditorScreen
import com.rostomusic.app.ui.onboarding.OnboardingScreen
import com.rostomusic.app.ui.player.BottomBar
import com.rostomusic.app.ui.player.BottomBarHeight
import com.rostomusic.app.ui.player.MiniPlayer
import com.rostomusic.app.ui.player.MiniPlayerHeight
import com.rostomusic.app.ui.player.PlayerScreen
import com.rostomusic.app.ui.search.SearchScreen
import com.rostomusic.app.ui.settings.SettingsScreen
import com.rostomusic.app.ui.stats.StatsScreen

@Composable
fun RostoApp(app: AppViewModel) {
    val settings = app.settings.collectAsStateWithLifecycle().value ?: return
    RostoTheme(settings) {
        CompositionLocalProvider(LocalApp provides app, LocalSettings provides settings) {
            Box(Modifier.fillMaxSize().background(Rosto.colors.background)) {
                val user by app.auth.user.collectAsStateWithLifecycle()
                val verified by app.auth.verified.collectAsStateWithLifecycle()
                val betaEnded by app.auth.betaEnded.collectAsStateWithLifecycle()
                val offlineTooLong by app.auth.offlineTooLong.collectAsStateWithLifecycle()
                // Beta rules, checked on start and on every return to the app (see AuthRepository.checkAccount).
                val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
                LaunchedEffect(lifecycle) {
                    lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { app.auth.checkAccount() }
                }
                when {
                    betaEnded -> com.rostomusic.app.ui.auth.BetaEndedScreen()
                    // An account with a verified address is required before anything else (only when accounts are on, see AuthRepository).
                    app.auth.enabled && user == null -> com.rostomusic.app.ui.auth.AuthScreen()
                    app.auth.enabled && !verified -> com.rostomusic.app.ui.auth.VerifyScreen()
                    app.auth.enabled && offlineTooLong -> com.rostomusic.app.ui.auth.OfflineScreen()
                    !settings.onboardingDone -> OnboardingScreen()
                    else -> MainScaffold(app)
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainScaffold(app: AppViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val state by app.playerState.collectAsStateWithLifecycle()
    val expanded by app.playerExpanded.collectAsStateWithLifecycle()
    val songMenu by app.songMenu.collectAsStateWithLifecycle()
    val artistPicker by app.artistPicker.collectAsStateWithLifecycle()
    // One artist: its page. Several: the sheet to choose (Material list, the main artist first).
    val openArtists: (List<String>) -> Unit = { names ->
        when {
            names.isEmpty() -> Unit
            names.size == 1 -> { app.collapsePlayer(); nav.go(Routes.collection(com.rostomusic.app.data.repo.CollectionType.ARTIST, names.first())) }
            else -> app.artistPicker.value = names
        }
    }
    val picker by app.playlistPicker.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val reduceMotion = LocalReduceMotion.current
    val hasSong = state.song != null
    val barVisible = route != Routes.LYRICS_EDITOR
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // From 600 dp wide (tablet, unfolded foldable, landscape) the tabs move to a rail on the start edge.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val wide = config.screenWidthDp >= 600
    // A phone held sideways is too low for fixed tabs: they hide and open on demand (menu button).
    val sideways = config.screenHeightDp < 480 && config.screenWidthDp > config.screenHeightDp
    val railWidth = if (wide && !sideways && barVisible) 80.dp else 0.dp
    val navRail = androidx.compose.material3.rememberWideNavigationRailState()
    val navScope = androidx.compose.runtime.rememberCoroutineScope()
    val openNav: (() -> Unit)? = if (sideways && barVisible) ({ navScope.launch { navRail.expand() } }) else null
    val tabsHeight = if (wide) 0.dp else BottomBarHeight
    val bottomInset = when {
        !barVisible -> navBar
        hasSong -> tabsHeight + MiniPlayerHeight + navBar
        else -> tabsHeight + navBar
    }
    val navigateTab: (com.rostomusic.app.ui.player.Tab) -> Unit = { tab ->
        // When the tab is already in the back stack (always true for Home), go back to its root
        // instead of restoring the page that was open inside it.
        val existing = runCatching { nav.getBackStackEntry(tab.pattern) }.getOrNull()
        if (existing != null) {
            nav.popBackStack(existing.destination.id, inclusive = false)
        } else {
            nav.navigate(tab.target) {
                popUpTo(Routes.HOME) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    LaunchedEffect(Unit) {
        app.messages.collect { m ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(context.getString(m.res, *m.args.toTypedArray()))
        }
    }
    LaunchedEffect(hasSong) { if (!hasSong) app.collapsePlayer() }
    BackHandler(expanded) { app.collapsePlayer() }

    // Motion comes from the Expressive scheme: spatial springs move things, effects springs fade them.
    val motion = MaterialTheme.motionScheme
    val enter = if (reduceMotion) fadeIn(tween(150)) else fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.98f)
    val exit = if (reduceMotion) fadeOut(tween(100)) else fadeOut(motion.fastEffectsSpec())
    val pageIn = if (reduceMotion) fadeIn(tween(150)) else slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec())
    val pageOut = if (reduceMotion) fadeOut(tween(100)) else slideOutVertically(motion.fastSpatialSpec()) { it } + fadeOut(motion.fastEffectsSpec())
    val quality by app.library.quality.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        com.rostomusic.app.core.design.LocalOpenArtists provides openArtists,
        com.rostomusic.app.core.design.LocalSongQuality provides quality,
        com.rostomusic.app.core.design.LocalNowPlaying provides com.rostomusic.app.core.design.NowPlaying(state.song?.id, state.isPlaying),
    ) {
    SharedTransitionLayout {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(com.rostomusic.app.core.design.LocalOpenArtists provides openArtists, com.rostomusic.app.core.design.LocalOpenNav provides openNav, LocalBottomInset provides bottomInset, LocalSharedScope provides this@SharedTransitionLayout, com.rostomusic.app.core.design.LocalSongQuality provides quality, com.rostomusic.app.core.design.LocalNowPlaying provides com.rostomusic.app.core.design.NowPlaying(state.song?.id, state.isPlaying)) {
                NavHost(
                    navController = nav,
                    startDestination = Routes.HOME,
                    modifier = Modifier.fillMaxSize().padding(start = railWidth),
                    // Pages opened on top of a tab (album, artist, infos...) rise from the bottom and
                    // go back down, like the full player; the screen below stays still. Tabs keep the fade.
                    enterTransition = { if (targetState.destination.route.isPage()) pageIn else enter },
                    exitTransition = { if (targetState.destination.route.isPage()) ExitTransition.None else exit },
                    // Popping back to a page: the page below slides/fades in like it did on the way in,
                    // instead of appearing instantly while the page above slides down.
                    popEnterTransition = {
                        if (targetState.destination.route.isPage()) pageIn
                        else if (initialState.destination.route.isPage()) EnterTransition.None else enter
                    },
                    popExitTransition = { if (initialState.destination.route.isPage()) pageOut else exit },
                ) {
                    composable(Routes.HOME) { Padded { HomeScreen(nav) } }
                    composable(Routes.SEARCH) { Padded { SearchScreen(nav) } }
                    composable(Routes.ALBUMS) { Padded { com.rostomusic.app.ui.library.AlbumsScreen(nav) } }
                    composable(Routes.SONGS) { Padded { com.rostomusic.app.ui.library.SongsScreen(nav) } }
                    composable(Routes.ARTISTS) { Padded { com.rostomusic.app.ui.library.ArtistsScreen(nav) } }
                    composable(
                        Routes.LIBRARY,
                        arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 }),
                    ) { e -> Padded { LibraryScreen(nav, e.arguments?.getInt("tab") ?: 0) } }
                    composable(Routes.SETTINGS) { Padded { SettingsScreen(nav) } }
                    composable(
                        Routes.COLLECTION,
                        arguments = listOf(
                            navArgument("type") { type = NavType.StringType },
                            navArgument("key") { type = NavType.StringType; defaultValue = "" },
                        ),
                    ) { NavScope { CollectionScreen(nav) } }
                    composable(Routes.INFO, arguments = listOf(navArgument("id") { type = NavType.LongType })) { Padded { SongInfoScreen(nav) } }
                    composable(Routes.LYRICS_EDITOR, arguments = listOf(navArgument("id") { type = NavType.LongType })) { Padded { LyricsEditorScreen(nav) } }
                    composable(
                        Routes.FILL,
                        arguments = listOf(navArgument("kind") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType }),
                    ) { Padded { com.rostomusic.app.ui.fill.FillScreen(nav) } }
                    for ((route, page) in listOf<Pair<String, @Composable () -> Unit>>(
                        Routes.ARTIST_SONGS to { com.rostomusic.app.ui.collection.ArtistSongsPage(nav) },
                        Routes.ARTIST_ALBUMS to { com.rostomusic.app.ui.collection.ArtistAlbumsPage(nav) },
                        Routes.ARTIST_CONCERTS to { com.rostomusic.app.ui.collection.ConcertsPage(nav) },
                    )) {
                        composable(
                            route,
                            arguments = listOf(
                                navArgument("type") { type = NavType.StringType; defaultValue = "artist" },
                                navArgument("key") { type = NavType.StringType; defaultValue = "" },
                            ),
                        ) { Padded { page() } }
                    }
                    composable(Routes.EQUALIZER) { Padded { EqualizerScreen(nav) } }
                    composable(Routes.DEBUG_LOG) { Padded { com.rostomusic.app.ui.settings.DebugLogScreen(nav) } }
                    composable(Routes.SAVED_MOTION) { Padded { com.rostomusic.app.ui.settings.SavedMotionScreen(nav) } }
                    composable(Routes.STATS) { Padded { StatsScreen(nav) } }
                    composable(Routes.CUSTOMIZE) { Padded { com.rostomusic.app.ui.home.CustomizeScreen(nav) } }
                }
            }

            val pageTone by app.pageTone.collectAsStateWithLifecycle()
            val playerTone by app.playerTone.collectAsStateWithLifecycle()
            // Status bar and gesture bar icons: dark on a light colour, light on a dark one. They follow
            // the open page's colour (Album, Artist, Infos), the full player's, or the theme.
            SystemBarIcons(
                top = if (expanded && hasSong) playerTone ?: Rosto.colors.background else pageTone?.second ?: Rosto.colors.background,
                bottom = if (expanded && hasSong) playerTone ?: Rosto.colors.background else pageTone?.second ?: Rosto.colors.card,
            )
            if (barVisible) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = railWidth)) {
              // One dock for the mini-player and the tabs; it takes the open page's colour (Album, Artist, Song).
              val tone = pageTone?.second
              val dock: @Composable () -> Unit = {
                val dc = Rosto.colors
                // Same pace as the page under it, so the dock never lags behind the page colour.
                val bg by androidx.compose.animation.animateColorAsState(
                    if (tone != null) dc.background else androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer,
                    // In with the page (180 ms), out as soon as it leaves (120 ms): no colour left behind.
                    if (reduceMotion) snap() else motion.defaultEffectsSpec(), label = "dock",
                )
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = Radius.card, topEnd = Radius.card))
                        .background(bg)
                        .navigationBarsPadding()
                ) {
                    AnimatedVisibility(
                        visible = hasSong && !expanded,
                        enter = if (reduceMotion) fadeIn(tween(150)) else fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 },
                        exit = if (reduceMotion) fadeOut(tween(100)) else fadeOut(motion.fastEffectsSpec()),
                    ) {
                        MiniPlayer(
                            state = state,
                            sharedScope = this@SharedTransitionLayout,
                            visibilityScope = this,
                            onExpand = { app.expandPlayer() },
                        )
                    }
                    if (!wide) BottomBar(route = route, onNavigate = navigateTab)
                }
              }
              CompositionLocalProvider(com.rostomusic.app.core.design.LocalSongQuality provides quality) {
                  if (tone != null) com.rostomusic.app.core.design.ToneScope(tone) { dock() } else dock()
              }
            }
            if (wide && !sideways && barVisible && !expanded) {
                com.rostomusic.app.ui.player.SideRail(
                    route = route, onNavigate = navigateTab,
                    modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight(),
                )
            }
            if (openNav != null && !expanded) com.rostomusic.app.ui.player.ModalTabsRail(route, navRail, navigateTab)

            AnimatedVisibility(
                visible = expanded && hasSong,
                enter = slideInVertically(if (reduceMotion) snap() else motion.slowSpatialSpec()) { it } + fadeIn(if (reduceMotion) tween(200) else motion.defaultEffectsSpec()),
                exit = slideOutVertically(if (reduceMotion) snap() else motion.defaultSpatialSpec()) { it } + fadeOut(if (reduceMotion) tween(150) else motion.defaultEffectsSpec()),
            ) {
                PlayerScreen(nav = nav, sharedScope = this@SharedTransitionLayout, visibilityScope = this)
            }

            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).padding(bottom = if (expanded) navBar + Space.x4 else bottomInset),
            ) { data ->
                Snackbar(
                    containerColor = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.padding(horizontal = Space.x4),
                ) { Text(data.visuals.message, style = Rosto.type.label) }
            }
        }
    }

    songMenu?.let { SongMenuSheet(it, nav) { app.songMenu.value = null } }
    artistPicker?.let { names ->
        com.rostomusic.app.ui.common.ArtistPickerSheet(names, onPick = { name ->
            app.artistPicker.value = null
            app.collapsePlayer()
            nav.go(Routes.collection(com.rostomusic.app.data.repo.CollectionType.ARTIST, name))
        }) { app.artistPicker.value = null }
    }
    }
    picker?.let { PlaylistPickerSheet(it) { app.playlistPicker.value = null } }
}

/** Every screen except the bottom bar's tabs (Home, Library, Artists, Settings) and Search is a page that opens on top. */
private fun String?.isPage() = this != null && this !in setOf(Routes.HOME, Routes.ALBUMS, Routes.SONGS, Routes.LIBRARY, Routes.ARTISTS, Routes.SETTINGS, Routes.SEARCH)

/** Keeps a screen below the status bar. The collection screen draws its banner behind it instead. */
@Composable
private fun AnimatedContentScope.Padded(content: @Composable () -> Unit) {
    NavScope { Box(Modifier.fillMaxSize().background(Rosto.colors.background).statusBarsPadding()) { content() } }
}

/** Gives the screen's transition to the covers that grow into the next page. */
@Composable
private fun AnimatedContentScope.NavScope(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalNavScope provides this, content = content)
}

/** Sets the status bar and navigation bar icons to dark or light from the colours under them. */
@Composable
private fun SystemBarIcons(top: androidx.compose.ui.graphics.Color, bottom: androidx.compose.ui.graphics.Color) {
    val view = androidx.compose.ui.platform.LocalView.current
    val lightTop = top.luminance() > 0.5f
    val lightBottom = bottom.luminance() > 0.5f
    SideEffect {
        var ctx = view.context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) ctx = ctx.baseContext
        val window = (ctx as? android.app.Activity)?.window ?: return@SideEffect
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, view)
        if (controller.isAppearanceLightStatusBars != lightTop) controller.isAppearanceLightStatusBars = lightTop
        if (controller.isAppearanceLightNavigationBars != lightBottom) controller.isAppearanceLightNavigationBars = lightBottom
    }
}

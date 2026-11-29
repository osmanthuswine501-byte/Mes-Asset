package com.rostomusic.app.ui.home

import com.rostomusic.app.core.design.pressClickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rostomusic.app.R
import com.rostomusic.app.core.design.CoverArt
import com.rostomusic.app.core.design.sharedCover
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space
import com.rostomusic.app.domain.SectionStyle

/** One thing a home section shows: a song, an album, a playlist or an artist. */
data class HomeItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val albumId: Long,
    val seed: String,
    val onClick: () -> Unit,
    val onPlay: (() -> Unit)? = null,
    /** Extra line for the ranked style, e.g. "31 écoutes". */
    val metric: String = "",
    /** Set for a song, which then shows its own cover. */
    val song: com.rostomusic.app.data.db.Song? = null,
    /** Lets the cover grow into the page it opens. */
    val sharedKey: String? = null,
    /** A song whose own cover stands for this item (artists, playlists), so no other song's picture is borrowed. */
    val artSong: com.rostomusic.app.data.db.Song? = null,
    /** An artist's own photo (the one of the Artists section); drawn instead of a cover when set. */
    val photo: String? = null,
)

/** Draws [items] in the shape the user picked. Each shape looks different on purpose. */
@Composable
fun StyledItems(items: List<HomeItem>, style: SectionStyle, round: Boolean = false, carousel: Boolean = false) {
    if (items.isEmpty()) return
    // Artist cards keep the carousel in every card-row style; the other rows scroll normally.
    if (carousel && style in listOf(SectionStyle.PORTRAIT, SectionStyle.LARGE, SectionStyle.CIRCLES)) {
        if (style == SectionStyle.PORTRAIT) CardCarousel(items, 200.dp, ratio = 0.8f) else ArtistCards(items)
        return
    }
    when (style) {
        SectionStyle.MOSAIC -> Mosaic(items, round)
        SectionStyle.WIDE -> WideRow(items, round)
        SectionStyle.PORTRAIT -> PortraitRow(items)
        SectionStyle.RANKED -> Ranked(items, round)
        SectionStyle.LIST -> CompactList(items, round)
        SectionStyle.GRID -> SmallGrid(items, round)
        SectionStyle.LARGE -> SquareRow(items, 120.dp, round)
        SectionStyle.STAGGERED -> Staggered(items)
        SectionStyle.CIRCLES -> ArtistCards(items)
        SectionStyle.ARTIST_BENTO -> ArtistBento(items)
        else -> WideRow(items, round)
    }
}

private val edge = PaddingValues(horizontal = Space.screen)

@Composable
private fun Cover(item: HomeItem, modifier: Modifier, radius: Dp, round: Boolean = false) {
    val now = com.rostomusic.app.core.design.LocalNowPlaying.current
    val art = item.song ?: item.artSong
    Box(Modifier.sharedCover(item.sharedKey).then(modifier)) {
        if (item.photo != null) com.rostomusic.app.core.design.BannerImage(
            item.photo, Modifier.matchParentSize().clip(if (round) CircleShape else RoundedCornerShape(radius)),
        )
        else if (art != null) CoverArt(art, Modifier.matchParentSize(), radius = if (round) 400.dp else radius)
        else CoverArt(item.albumId, item.seed, Modifier.matchParentSize(), radius = if (round) 400.dp else radius)
        // The playing song shows the moving bars wherever it appears.
        if (item.song != null && item.song.id == now.songId) {
            com.rostomusic.app.core.design.NowPlayingOverlay(
                now.playing,
                Modifier.matchParentSize().clip(RoundedCornerShape(if (radius == 0.dp) 0.dp else Radius.image)),
            )
        }
    }
}

@Composable
private fun isNow(item: HomeItem): Boolean = item.song != null && item.song.id == com.rostomusic.app.core.design.LocalNowPlaying.current.songId

@Composable
private fun TwoLines(item: HomeItem, modifier: Modifier = Modifier, center: Boolean = false, onImage: Boolean = false) {
    val c = Rosto.colors
    Column(modifier) {
        Text(
            item.title, style = Rosto.type.bodyStrong, color = if (onImage) Color.White else c.textPrimary, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = if (center) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth(),
        )
        if (item.subtitle.isNotEmpty()) {
            Text(
                item.subtitle, style = Rosto.type.label, color = if (onImage) Color.White.copy(alpha = 0.85f) else c.textSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (center) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** One large tile, one wide card and two small covers. */
@Composable
private fun Mosaic(items: List<HomeItem>, round: Boolean) {
    val c = Rosto.colors
    Row(Modifier.padding(edge).fillMaxWidth().height(148.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val big = items[0]
        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(Radius.tile)).clickable(role = Role.Button, onClick = big.onClick)) {
            Cover(big, Modifier.fillMaxSize(), 20.dp)
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(c.card).padding(horizontal = Space.x3, vertical = Space.x2)) {
                TwoLines(big)
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.getOrNull(1)?.let { item ->
                Row(
                    Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(Radius.tile)).background(c.card)
                        .clickable(role = Role.Button, onClick = item.onClick).padding(Space.x2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(item, Modifier.fillMaxHeight().aspectRatio(1f), Radius.small, round)
                    Spacer(Modifier.width(Space.x2))
                    TwoLines(item, Modifier.weight(1f))
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in 2..3) {
                    val item = items.getOrNull(i)
                    if (item == null) Spacer(Modifier.weight(1f))
                    else Box(
                        Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(Radius.tile))
                            .clickable(role = Role.Button, onClick = item.onClick)
                            .semantics { contentDescription = item.title },
                    ) { Cover(item, Modifier.fillMaxSize(), 16.dp, round) }
                }
            }
        }
    }
}

/** Pills in the colour of their cover, scrolling sideways in up to three staggered rows. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WideRow(items: List<HomeItem>, round: Boolean) {
    val rows = when { items.size >= 6 -> 3; items.size >= 3 -> 2; else -> 1 }
    val rowHeight = 56.dp
    androidx.compose.foundation.lazy.grid.LazyHorizontalGrid(
        rows = androidx.compose.foundation.lazy.grid.GridCells.Fixed(rows),
        modifier = Modifier.fillMaxWidth().height(rowHeight * rows + Space.x2 * (rows - 1)),
        contentPadding = edge,
        horizontalArrangement = Arrangement.spacedBy(Space.x2),
        verticalArrangement = Arrangement.spacedBy(Space.x2),
    ) {
        items(items.size, key = { items[it].key }) { i ->
            val item = items[i]
            HomePill(item, Modifier.widthIn(max = 280.dp))
        }
    }
}

@Composable
private fun PortraitRow(items: List<HomeItem>) = CardRow(items, 120.dp, ratio = 0.8f)

@Composable
private fun SquareRow(items: List<HomeItem>, size: Dp, round: Boolean, centered: Boolean = false) = CardRow(items, size)

/** A plain row of cards that scrolls normally (no carousel effect). */
@Composable
private fun CardRow(items: List<HomeItem>, width: Dp, ratio: Float = 1f) {
    LazyRow(contentPadding = edge, horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
        items(items, key = { it.key }) { item ->
            ItemToneCard(item, Modifier.width(width), ratio = ratio)
        }
    }
}

/**
 * Home rows of cards as the Material multi-browse carousel: large, medium and small items, 28 dp
 * corners, 8 dp apart, 16 dp from the edges. The card text fades out as an item shrinks, so no
 * cut words show on the narrow ones. The section's "›" is the carousel's "show all".
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CardCarousel(items: List<HomeItem>, width: Dp, ratio: Float = 1f) {
    val state = androidx.compose.material3.carousel.rememberCarouselState { items.size }
    // Card height: the picture at [ratio], then the two text lines (24 + 20 dp) and 8 dp below.
    androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel(
        state = state,
        preferredItemWidth = width,
        modifier = Modifier.fillMaxWidth().height(width / ratio + 52.dp),
        itemSpacing = Space.x2,
        contentPadding = edge,
        // Free fling: the row runs on with the finger's speed, then settles on a card.
        flingBehavior = androidx.compose.material3.carousel.CarouselDefaults.multiBrowseFlingBehavior(state),
    ) { index ->
        val item = items[index]
        val info = carouselItemDrawInfo
        ItemToneCard(
            item,
            Modifier.fillMaxSize().maskClip(RoundedCornerShape(28.dp)),
            ratio = ratio,
            textAlpha = { if (info.maxSize <= 0f) 1f else ((info.size / info.maxSize - 0.6f) / 0.4f).coerceIn(0f, 1f) },
        )
    }
}

/** The picture an item's colours are measured from. */
private fun itemModel(item: HomeItem): Any? = item.photo ?:
    (item.song ?: item.artSong)?.artUri ?: if (item.albumId != -1L) com.rostomusic.app.data.db.Song.albumArtUri(item.albumId) else null

/** A card in the colour of its cover (album, song or playlist). */
@Composable
private fun ItemToneCard(item: HomeItem, modifier: Modifier, ratio: Float = 1f, textAlpha: () -> Float = { 1f }) {
    com.rostomusic.app.core.design.ToneCard(
        itemModel(item), item.title, item.subtitle, item.onClick, modifier.sharedCover(item.sharedKey),
        meta = item.metric.ifEmpty { null }, coverRatio = ratio, textAlpha = textAlpha,
    ) { m -> Cover(item, m, 0.dp) }
}

/** The cover colours of a home item, for its pill. */
@Composable
internal fun itemPill(item: HomeItem): com.rostomusic.app.core.design.PillColors {
    val c = Rosto.colors
    val model = itemModel(item)
    return com.rostomusic.app.core.design.rememberPillColors(model, com.rostomusic.app.core.design.PillColors(c.card, c.textPrimary, c.textSecondary))
}

/** The most played, as pills two by two; the play count goes under the name. */
@Composable
private fun Ranked(items: List<HomeItem>, round: Boolean) = PillGrid(items.take(6)) { it.copy(subtitle = listOf(it.subtitle, it.metric).filter { s -> s.isNotEmpty() }.joinToString(" · ")) }

@Composable
private fun CompactList(items: List<HomeItem>, round: Boolean) = PillGrid(items.take(8))

/** Pills two by two. */
@Composable
private fun PillGrid(items: List<HomeItem>, shown: (HomeItem) -> HomeItem = { it }) {
    Column(Modifier.padding(edge), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
        items.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                pair.forEach { HomePill(shown(it), Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** The one pill of the home screen: 56 dp, a 40 dp round cover, the name and one line under it, in the cover's colour. */
@Composable
private fun HomePill(item: HomeItem, modifier: Modifier) {
    val pill = itemPill(item)
    Row(
        modifier.height(56.dp).pressClickable(role = Role.Button, onClick = item.onClick).clip(CircleShape).background(pill.container)
            .padding(start = Space.x2, end = Space.x3),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(item, Modifier.size(40.dp), 20.dp, true)
        Column(Modifier.weight(1f, fill = false).padding(start = Space.x3)) {
            Text(item.title, style = Rosto.type.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = pill.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotEmpty()) Text(item.subtitle, style = Rosto.type.caption, color = pill.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SmallGrid(items: List<HomeItem>, round: Boolean) {
    val c = Rosto.colors
    Column(Modifier.padding(edge), verticalArrangement = Arrangement.spacedBy(Space.x3)) {
        // Three per row: the title gets two lines (Label Large), the artist one; the text sits inside
        // the rounded press area, inset so the corner never cuts the first letter.
        items.take(6).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(Space.x2), verticalAlignment = Alignment.Top) {
                row.forEach { item ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.tile)).clickable(role = Role.Button, onClick = item.onClick)) {
                        Cover(item, Modifier.fillMaxWidth().aspectRatio(1f), 14.dp, round)
                        Spacer(Modifier.height(6.dp))
                        Text(item.title, style = Rosto.type.label, color = c.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = Space.x1))
                        if (item.subtitle.isNotEmpty()) {
                            Text(item.subtitle, style = Rosto.type.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = Space.x1))
                        }
                        Spacer(Modifier.height(Space.x1))
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Staggered(items: List<HomeItem>) {
    Row(Modifier.padding(edge), horizontalArrangement = Arrangement.spacedBy(Space.x2), verticalAlignment = Alignment.Top) {
        for (col in 0..1) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                items.take(6).filterIndexed { i, _ -> i % 2 == col }.forEachIndexed { row, item ->
                    val tall = (row + col) % 2 == 0
                    ItemToneCard(item, Modifier.fillMaxWidth(), ratio = if (tall) 0.8f else 1.2f)
                }
            }
        }
    }
}

/** Artists as bento cards: square photo, name and count inside one card. */
/** Artists as cards in the colour of one of their covers. */
@Composable
private fun ArtistCards(items: List<HomeItem>) = CardCarousel(items, 200.dp)

/** One large artist, two smaller ones, then the others as pills; all in the colours of their covers. */
@Composable
private fun ArtistBento(items: List<HomeItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.x2)) {
        Row(Modifier.padding(edge).fillMaxWidth().height(208.dp), horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
            val big = items[0]
            val bigPill = itemPill(big)
            Column(
                Modifier.weight(2f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(bigPill.container)
                    .clickable(role = Role.Button, onClick = big.onClick).padding(Space.x3),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Cover(big, Modifier.size(124.dp), 0.dp, round = true)
                Spacer(Modifier.height(Space.x3))
                Text(big.title, style = Rosto.type.bodyStrong, color = bigPill.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Space.x2)) {
                for (i in 1..2) items.getOrNull(i)?.let { item ->
                    val pill = itemPill(item)
                    Column(
                        Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(pill.container)
                            .clickable(role = Role.Button, onClick = item.onClick).padding(Space.x2),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Cover(item, Modifier.size(56.dp), 0.dp, round = true)
                        Spacer(Modifier.height(Space.x1))
                        Text(item.title, style = Rosto.type.label, color = pill.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        val rest = items.drop(3).take(6)
        if (rest.isNotEmpty()) {
            LazyRow(contentPadding = edge, horizontalArrangement = Arrangement.spacedBy(Space.x2)) {
                items(rest, key = { it.key }) { item -> HomePill(item.copy(subtitle = ""), Modifier.widthIn(max = 280.dp)) }
            }
        }
    }
}

/** Card with a small icon and two lines, used by the fixed sections. */
@Composable
fun InfoTile(icon: Int?, value: String, label: String, modifier: Modifier = Modifier, iconTint: Color? = null, onClick: (() -> Unit)? = null) {
    val c = Rosto.colors
    Column(
        modifier.clip(RoundedCornerShape(Radius.tile)).background(c.card)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(Space.x4),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        if (icon != null) RIcon(icon, null, tint = iconTint ?: c.textPrimary, size = 22.dp)
        else Text(value, style = Rosto.type.title, color = c.textPrimary, maxLines = 1)
        Column {
            if (icon != null && value.isNotEmpty()) Text(value, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 2)
            Text(label, style = Rosto.type.caption, color = c.textSecondary, maxLines = 2)
        }
    }
}

@Composable
fun stylesLabel(style: SectionStyle): String = stringResource(
    when (style) {
        SectionStyle.MOSAIC -> R.string.style_mosaic
        SectionStyle.WIDE -> R.string.style_wide
        SectionStyle.PORTRAIT -> R.string.style_portrait
        SectionStyle.RANKED -> R.string.style_ranked
        SectionStyle.LIST -> R.string.style_list
        SectionStyle.GRID -> R.string.style_grid
        SectionStyle.LARGE -> R.string.style_large
        SectionStyle.STAGGERED -> R.string.style_staggered
        SectionStyle.CIRCLES -> R.string.style_circles
        SectionStyle.ARTIST_BENTO -> R.string.style_artist_bento
        SectionStyle.ROUND -> R.string.style_round
        SectionStyle.TILES -> R.string.style_tiles
        SectionStyle.FIXED -> R.string.style_fixed
    }
)

package com.rostomusic.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.rostomusic.app.core.design.Radius
import com.rostomusic.app.core.design.pressClickable
import com.rostomusic.app.core.design.RIcon
import com.rostomusic.app.core.design.Rosto
import com.rostomusic.app.core.design.Space

/** Square cover with a title and subtitle, used in horizontal rows and grids. */
@Composable
fun MediaTile(
    albumId: Long,
    seed: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 136.dp,
    circle: Boolean = false,
    onPlay: (() -> Unit)? = null,
    /** Lets the cover grow into the page it opens. */
    sharedKey: String? = null,
    /** A song of the album: its animated cover plays on the tile (single covers only, never mosaics). */
    motionSong: com.rostomusic.app.data.db.Song? = null,
) {
    val c = Rosto.colors
    val sized = if (width != null) modifier.width(width) else modifier
    val motion = if (motionSong != null && !circle) rememberAlbumMotion(motionSong) else null
    Column(
        sized.clip(RoundedCornerShape(Radius.cover)).pressClickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = if (circle) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            if (motion == null || motion.showStill) {
                CoverArt(albumId, seed, Modifier.sharedCover(sharedKey).fillMaxWidth().aspectRatio(1f).then(if (circle) Modifier.clip(com.rostomusic.app.core.design.cookie9()) else Modifier), radius = if (circle) 400.dp else Radius.cover)
            } else {
                Box(Modifier.sharedCover(sharedKey).fillMaxSize().clip(RoundedCornerShape(Radius.cover)).background(c.card)) { MotionLayer(motion, limited = true) }
            }
            if (onPlay != null) {
                val description = stringResource(R.string.cd_play_item, title)
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(Space.x2)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(c.accent)
                        .clickable(role = Role.Button, onClick = onPlay)
                        .semantics { contentDescription = description },
                    contentAlignment = Alignment.Center,
                ) { RIcon(R.drawable.ic_play_filled, null, tint = c.onAccent, size = 16.dp) }
            }
        }
        Spacer(Modifier.height(Space.x2))
        Text(
            title, style = Rosto.type.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = if (circle) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth(),
        )
        if (subtitle.isNotEmpty()) {
            Text(
                subtitle, style = Rosto.type.label, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                textAlign = if (circle) TextAlign.Center else TextAlign.Start, modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(Space.x1))
    }
}

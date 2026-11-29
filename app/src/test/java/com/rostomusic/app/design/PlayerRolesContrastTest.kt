package com.rostomusic.app.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.rostomusic.app.core.design.Palette
import com.rostomusic.app.core.design.coverScheme
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The player's colours (PixelPlayer's roles on a Tonal Spot scheme) keep Material's contrast on
 * covers of every kind, in both themes: 4.5:1 for text, 3:1 for the controls and their icons.
 */
class PlayerRolesContrastTest {
    private val seeds = listOf(
        Color(0xFFDC963C), Color(0xFFA02828), Color(0xFF285AA0), Color(0xFF288250),
        Color(0xFFC8A014), Color(0xFF5A3C96), Color(0xFF808080), Color(0xFF0C0C0E), Color(0xFFE6E6E6),
    )

    @Test
    fun rolesKeepContrast() {
        val report = StringBuilder()
        for (seed in seeds) for (dark in listOf(false, true)) {
            val s = coverScheme(seed, dark)
            val bg = s.primaryContainer
            fun check(what: String, a: Color, b: Color, min: Float) {
                val r = Palette.contrast(a, b)
                if (r < min) report.append("seed=${Integer.toHexString(seed.hashCode())} dark=$dark $what=$r < $min\n")
            }
            check("text", s.onPrimaryContainer, bg, 4.5f)
            check("skip button", s.primary, bg, 3f)
            check("skip icon", s.onPrimary, s.primary, 3f)
            check("play icon", s.onTertiaryFixed, s.tertiaryFixedDim, 3f)
            check("progress", s.onPrimaryContainer, s.onPrimaryContainer.copy(alpha = 0.2f).compositeOver(bg), 3f)
            check("chip text", s.onPrimaryContainer, s.onPrimaryContainer.copy(alpha = 0.12f).compositeOver(bg), 4.5f)
            check("group icon", s.onSurface, s.surfaceContainerLowest, 4.5f)
            // Pages on the cover's surface (album, artist, playlist, song info, output sheet).
            for ((name, bgRole) in listOf("surface" to s.surface, "card" to s.surfaceContainerLow, "filled card" to s.surfaceContainerHighest)) {
                check("page text on $name", s.onSurface, bgRole, 4.5f)
                check("page second line on $name", s.onSurfaceVariant, bgRole, 4.5f)
            }
            check("page button", s.primary, s.surface, 3f)
            check("page button icon", s.onPrimary, s.primary, 4.5f)
            check("tonal content", s.onSecondaryContainer, s.secondaryContainer, 4.5f)
            check("current row text", s.onPrimaryContainer, s.primaryContainer, 4.5f)
        }
        assertTrue(report.toString(), report.isEmpty())
    }
}

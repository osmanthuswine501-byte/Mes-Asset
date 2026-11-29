package com.rostomusic.app.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.rostomusic.app.core.design.Palette
import com.rostomusic.app.core.design.coverScheme
import com.rostomusic.app.core.design.pageBackground
import com.rostomusic.app.core.design.seedFromPixels
import org.junit.Assert.assertTrue
import org.junit.Test

/** Grey, black and white covers keep their real look; a colourful cover keeps its colour. */
class NeutralCoverTest {
    private fun cover(base: Int, spot: Int = base, spotShare: Float = 0f): IntArray {
        val n = 160 * 160
        val spots = (n * spotShare).toInt()
        return IntArray(n) { if (it < spots) spot else base }
    }

    private fun page(pixels: IntArray, dark: Boolean): Color = pageBackground(seedFromPixels(pixels)!!, dark)

    @Test
    fun blackCoverWithSmallMagentaTitleGivesDarkPageInBothThemes() {
        val px = cover(Color(12, 12, 14).toArgb(), Color(230, 20, 140).toArgb(), 0.05f)
        for (dark in listOf(false, true)) {
            val bg = page(px, dark)
            println("black dark=$dark bg=${Integer.toHexString(bg.toArgb())} lum=${bg.luminance()}")
            assertTrue("black cover page too light ($dark): ${bg.luminance()}", bg.luminance() < 0.03f)
        }
    }

    @Test
    fun greyCoverGivesGreyPageNearItsTone() {
        val px = cover(Color(128, 128, 126).toArgb())
        for (dark in listOf(false, true)) {
            val bg = page(px, dark)
            println("grey dark=$dark bg=${Integer.toHexString(bg.toArgb())} lum=${bg.luminance()}")
            val hct = com.materialkolor.hct.Hct.fromInt(bg.toArgb())
            assertTrue("grey cover page is coloured: chroma ${hct.chroma}", hct.chroma < 8)
            assertTrue("grey cover page tone ${hct.tone}", hct.tone in 35.0..71.0)
        }
    }

    @Test
    fun colourfulCoverKeepsItsHue() {
        val px = cover(Color(160, 40, 40).toArgb())
        val bg = page(px, true)
        val hct = com.materialkolor.hct.Hct.fromInt(bg.toArgb())
        assertTrue("colourful cover lost its colour: chroma ${hct.chroma}", hct.chroma > 15)
    }

    @Test
    fun inkOnNeutralPagesReads() {
        for (base in listOf(Color(12, 12, 14), Color(128, 128, 126), Color(240, 240, 240))) {
            val seed = seedFromPixels(cover(base.toArgb()))!!
            for (dark in listOf(false, true)) {
                val s = coverScheme(seed, dark)
                val c = Palette.contrast(s.onPrimaryContainer, s.primaryContainer)
                assertTrue("ink contrast $c on ${Integer.toHexString(base.toArgb())}", c >= 4.5f)
            }
        }
    }
}

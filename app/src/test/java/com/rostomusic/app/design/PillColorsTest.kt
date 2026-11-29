package com.rostomusic.app.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.rostomusic.app.core.design.pillColors
import org.junit.Assert.assertTrue
import org.junit.Test

/** The text on a cover-coloured pill stays readable (WCAG 4.5:1) for any cover, light or dark theme. */
class PillColorsTest {
    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance() + 0.05; val l2 = b.luminance() + 0.05
        return (maxOf(l1, l2) / minOf(l1, l2)).toDouble()
    }

    @Test
    fun textOnPillIsReadable() {
        val seeds = listOf(0xFF5B3A8C, 0xFFF5C518, 0xFF0B6E79, 0xFFC0392B, 0xFF7A5C00, 0xFF111111, 0xFFEEEEEE, 0xFF2E7D32, 0xFFE91E63, 0xFF8D6E63)
        for (seed in seeds) for (dark in listOf(false, true)) {
            val p = pillColors(Color(seed), dark)
            val main = contrast(p.content, p.container)
            val second = contrast(p.secondary.compositeOver(p.container), p.container)
            assertTrue("seed ${seed.toString(16)} dark=$dark main=$main", main >= 4.5)
            assertTrue("seed ${seed.toString(16)} dark=$dark second=$second", second >= 4.5)
        }
    }
}

package com.rostomusic.app.design

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rostomusic.app.ui.player.BottomBar
import com.rostomusic.app.ui.Routes
import com.rostomusic.app.core.design.RostoTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The bottom bar shows its four tabs side by side, each a quarter of the width. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class NavBarProbe {
    @get:Rule val rule = createComposeRule()

    @Test
    fun fourTabsShareTheWidth() {
        rule.setContent { RostoTheme(com.rostomusic.app.data.settings.Settings()) { BottomBar(Routes.HOME) {} } }
        val widths = listOf("Accueil", "Bibliothèque", "Artistes", "Réglages").map { l ->
            rule.onAllNodesWithText(l).fetchSemanticsNodes().first().boundsInRoot.width
        }
        println("NAVWIDTHS $widths")
        widths.forEach { assertEquals(200f, it, 1f) }
    }
}

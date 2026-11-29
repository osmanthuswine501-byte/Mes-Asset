package com.rostomusic.app.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rostomusic.app.R

/** Every colour used by the app. Screens never hard-code a colour. */
@Immutable
data class RostoColors(
    val background: Color,
    val card: Color,
    val surfaceAlt: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val hairline: Color,
    val accent: Color,
    val onAccent: Color,
    /** Accent shade that stays readable as text on the background. */
    val accentText: Color,
    val danger: Color,
    val vinyl: Color,
    val vinylGroove: Color,
    val isDark: Boolean,
    /** Material 3 Expressive tonal container: selected pills, tonal buttons, the tab indicator. */
    val accentContainer: Color = Color.Transparent,
    val onAccentContainer: Color = Color.Transparent,
)

object Palette {
    val InkDark = Color(0xFF14151A)
    /** Dark theme text (ui-ux-pro-max music palette, foreground). */
    val InkLight = Color(0xFFF8FAFC)
    /** Play green, the one accent of the app (ui-ux-pro-max music palette, accent). */
    val DefaultAccent = Color(0xFF22C55E)
    val AccentPresets = listOf(Color(0xFFFF4A1C), Color(0xFF22C55E), Color(0xFFC2378F), Color(0xFF3B9EFF))

    fun colors(dark: Boolean, accent: Color): RostoColors {
        // Dark is the reference look (ui-ux-pro-max, music: deep background so the covers stand out).
        val bg = if (dark) Color(0xFF0F0F23) else Color(0xFFF5F6FA)
        val text = if (dark) InkLight else InkDark
        // Expressive tonal surfaces: the accent leaks a little into cards and containers (4 % and 10 %),
        // the page itself stays neutral so covers carry the colour.
        val card = tint(if (dark) Color(0xFF1B1B30) else Color(0xFFFFFFFF), accent, 0.04f)
        val surfaceAlt = tint(if (dark) Color(0xFF27273B) else Color(0xFFECEEF4), accent, 0.10f)
        val container = tint(if (dark) Color(0xFF27273B) else Color(0xFFECEEF4), accent, if (dark) 0.30f else 0.26f)
        return RostoColors(
            background = bg,
            card = card,
            surfaceAlt = surfaceAlt,
            textPrimary = text,
            textSecondary = if (dark) Color(0xFF94A3B8) else Color(0xFF4C5060),
            // 5:1 on the dark background, so small captions stay readable.
            textMuted = if (dark) Color(0xFF8590A6) else Color(0xFF6B6F7E),
            hairline = text.copy(alpha = 0.08f),
            accent = accent,
            onAccent = onColor(accent),
            accentText = readableOn(accent, bg),
            danger = if (dark) Color(0xFFFF6B6B) else Color(0xFFC62F2F),
            vinyl = if (dark) Color(0xFF0A0A0C) else Color(0xFF17181D),
            vinylGroove = Color(0xFFFFFFFF).copy(alpha = if (dark) 0.07f else 0.09f),
            isDark = dark,
            accentContainer = container,
            onAccentContainer = if (dark) InkLight else InkDark,
        )
    }

    /** [base] with [tint] laid over it at [amount] opacity. */
    fun tint(base: Color, tint: Color, amount: Float): Color = tint.copy(alpha = amount).compositeOver(base)

    /**
     * Material 3 Expressive colours from the wallpaper (Material You), laid on the app's own roles:
     * a tinted background, lighter cards, tinted pills and the wallpaper's main colour as accent.
     */
    fun dynamic(s: androidx.compose.material3.ColorScheme, dark: Boolean): RostoColors {
        // Tonal hierarchy: page on surface, cards one step up (surfaceContainerHigh); the dock uses surfaceContainer (level 2).
        val bg = s.surface
        return RostoColors(
            background = bg,
            card = s.surfaceContainerHigh,
            surfaceAlt = s.secondaryContainer,
            textPrimary = s.onSurface,
            textSecondary = s.onSurfaceVariant,
            // Low-emphasis text is on-surface-variant (outline is for borders, under 4.5:1 on small text).
            textMuted = s.onSurfaceVariant,
            hairline = s.onSurface.copy(alpha = 0.08f),
            accent = s.primary,
            onAccent = s.onPrimary,
            accentText = readableOn(s.primary, bg),
            danger = s.error,
            vinyl = if (dark) Color(0xFF0A0A0C) else Color(0xFF17181D),
            vinylGroove = Color(0xFFFFFFFF).copy(alpha = if (dark) 0.07f else 0.09f),
            isDark = dark,
            accentContainer = s.primaryContainer,
            onAccentContainer = s.onPrimaryContainer,
        )
    }

    fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return if (la > lb) la / lb else lb / la
    }

    /** Ink or white, whichever reads better on [background]. */
    fun onColor(background: Color): Color =
        if (contrast(InkDark, background) >= contrast(Color.White, background)) InkDark else Color.White

    /** Moves [color] toward black or white until it reaches text contrast on [background]. */
    fun readableOn(color: Color, background: Color, target: Float = 4.5f): Color {
        val toward = if (background.luminance() > 0.5f) Color.Black else Color.White
        var c = color
        var i = 0
        while (contrast(c, background) < target && i < 20) {
            c = Color(
                red = c.red + (toward.red - c.red) * 0.1f,
                green = c.green + (toward.green - c.green) * 0.1f,
                blue = c.blue + (toward.blue - c.blue) * 0.1f,
            )
            i++
        }
        return c
    }

    /** Soft, stable colour for a genre chip or a missing cover. */
    fun hueOf(seed: String): Float = ((seed.lowercase().hashCode() % 360) + 360) % 360f
}

/** Spacing follows a 4dp grid with 8dp as the main step. */
object Space {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 20.dp
    val x6 = 24.dp
    val x8 = 32.dp
    val x10 = 40.dp
    val x12 = 48.dp
    val screen = 20.dp
    val touch = 48.dp
}

/**
 * Material 3 Expressive corners, larger than before: 12 for pictures and small tiles, 16 for cards, tiles
 * and the playing song, 28 for sheets, dialogs and the bottom dock; fully round for buttons, chips and
 * the tab pill. Buttons and chips also morph between round and 12 while pressed or selected.
 */
object Radius {
    val image = 12.dp
    val tile = 16.dp
    val small = image
    val cover = image
    /** Sheets, dialogs, the bottom dock. */
    val card = 28.dp
    /** Corner of a pressed or selected button and chip. */
    val morph = 12.dp
    /** Only the record label of the vinyl stays round. */
    val disc = 999.dp
}

/** Four cover sizes only. */
object CoverSize {
    /** Queue and dense lists. */
    val s = 40.dp
    /** Song rows and the mini-player. */
    val m = 48.dp
    /** Album list and pins. */
    val l = 56.dp
    /** Rows of covers. */
    val xl = 148.dp
}

/** Shared see-through values, instead of numbers repeated across screens. */
object Alpha {
    /** Background of the playing song. */
    const val NOW_PLAYING = 0.14f
    /** Veil over a picture. */
    const val SCRIM = 0.40f
}

/**
 * Google Sans Flex (fonts.google.com, OFL 1.1, text in assets/licenses), the variable family of
 * Google's Material 3 Expressive interfaces. The weights of the M3 scale come from the "wght" axis;
 * "ROND" 100 gives the rounded terminals (the skill does not cover this axis). On Android 7 (no
 * variable fonts) the regular cut is used.
 */
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun flex(weight: FontWeight): androidx.compose.ui.text.font.Font = Font(
    resId = R.font.google_sans_flex,
    weight = weight,
    variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
        androidx.compose.ui.text.font.FontVariation.weight(weight.weight),
        androidx.compose.ui.text.font.FontVariation.Setting("ROND", 100f),
    ),
)

val GoogleSansFlex = FontFamily(flex(FontWeight.Normal), flex(FontWeight.Medium), flex(FontWeight.SemiBold), flex(FontWeight.Bold))

private val NoTrim = androidx.compose.ui.text.style.LineHeightStyle(
    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
    androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
)

/** The 30 Material 3 styles (sizes, line heights, tracking and weights untouched); only the family is Google Sans Flex. */
private val M3Scale = androidx.compose.material3.Typography()

private fun TextStyle.appFont(tabular: Boolean = false): TextStyle =
    copy(fontFamily = GoogleSansFlex, lineHeightStyle = NoTrim, fontFeatureSettings = if (tabular) "tnum" else null)

/**
 * The app's text roles, each one a style of the Material 3 type scale (typography.md and
 * typography-expressive.md): no size of its own, so nothing sits between two steps of the scale.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Immutable
data class RostoType(
    /** Screen titles: Display Small, emphasized (36/44). */
    val display: TextStyle = M3Scale.displaySmallEmphasized.appFont(),
    /** Section titles: Headline Small, emphasized (24/32). */
    val title: TextStyle = M3Scale.headlineSmallEmphasized.appFont(),
    /** Page and sheet headings: Title Large, emphasized (22/28). */
    val heading: TextStyle = M3Scale.titleLargeEmphasized.appFont(),
    /** Reading text: Body Large (16/24). */
    val body: TextStyle = M3Scale.bodyLarge.appFont(),
    /** Row titles and actions: Title Medium, emphasized (16/24, bold). */
    val bodyStrong: TextStyle = M3Scale.titleMediumEmphasized.appFont(),
    // Figures keep a fixed width ("tnum") so times and counters never shift while they change.
    /** Second lines and buttons: Label Large (14/20). */
    val label: TextStyle = M3Scale.labelLarge.appFont(tabular = true),
    /** Captions and counters: Label Medium (12/16). */
    val caption: TextStyle = M3Scale.labelMedium.appFont(tabular = true),
    /** Hero headline of the full player: Headline Medium, emphasized (28/36). */
    val headline: TextStyle = M3Scale.headlineMediumEmphasized.appFont(),
)

val LocalRostoColors = staticCompositionLocalOf { Palette.colors(false, Palette.DefaultAccent) }
val LocalRostoType = staticCompositionLocalOf { RostoType() }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalHapticsEnabled = staticCompositionLocalOf { true }

package com.rostomusic.app.core.design

import android.provider.Settings.Global
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.rostomusic.app.data.settings.Settings
import com.rostomusic.app.data.settings.ThemeMode

object Rosto {
    val colors: RostoColors
        @Composable @ReadOnlyComposable get() = LocalRostoColors.current
    val type: RostoType
        @Composable @ReadOnlyComposable get() = LocalRostoType.current
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RostoTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.DUSK, ThemeMode.OLED -> true
    }
    val mode = settings.themeMode
    val accent = Color(settings.accent)
    val context = LocalContext.current
    val dynamic = settings.dynamicColor && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    // Material You: the wallpaper's own colour scheme goes to Material untouched, every role keeps its meaning.
    // Without it, the whole scheme is generated from the chosen accent by Material's own algorithm
    // (tonal spot), so every role (surfaces, containers, on-colours) is a real Material 3 role.
    val dynamicScheme = remember(dark, dynamic, accent, mode) {
        val base = if (dynamic) (if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context))
        else com.materialkolor.dynamicColorScheme(
            seedColor = accent, isDark = dark, isAmoled = false, style = com.materialkolor.PaletteStyle.TonalSpot,
            specVersion = com.materialkolor.dynamiccolor.ColorSpec.SpecVersion.SPEC_2025,
        )
        when (mode) {
            ThemeMode.DUSK -> base.dusk()
            ThemeMode.OLED -> base.oled()
            else -> base
        }
    }
    val colors = remember(dark, dynamicScheme) { Palette.dynamic(dynamicScheme, dark) }
    val type = remember { RostoType() }
    val reduceMotion = remember {
        runCatching { Global.getFloat(context.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    CompositionLocalProvider(
        LocalRostoColors provides colors,
        LocalRostoType provides type,
        LocalReduceMotion provides reduceMotion,
        LocalHapticsEnabled provides settings.haptics,
    ) {
        // Material 3 Expressive: spring motion for Material's own components (sheets, menus, switches).
        // Colours, type and shapes are still the app's own.
        androidx.compose.material3.MaterialExpressiveTheme(
            colorScheme = dynamicScheme, motionScheme = androidx.compose.material3.MotionScheme.expressive(),
            shapes = materialShapes(), typography = remember { materialType() },
        ) { CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides PressIndication, content = content) }
    }
}

/** Dusk: the dark surfaces lifted toward their text colour, a softer dark. */
private fun androidx.compose.material3.ColorScheme.dusk(): androidx.compose.material3.ColorScheme {
    fun l(c: Color, k: Float) = androidx.compose.ui.graphics.lerp(c, onSurface, k)
    return copy(
        background = l(surface, .07f), surface = l(surface, .07f), surfaceDim = l(surface, .07f),
        surfaceContainerLowest = l(surfaceContainerLowest, .05f), surfaceContainerLow = l(surfaceContainerLow, .08f),
        surfaceContainer = l(surfaceContainer, .08f), surfaceContainerHigh = l(surfaceContainerHigh, .09f),
        surfaceContainerHighest = l(surfaceContainerHighest, .1f), surfaceVariant = l(surfaceVariant, .1f), surfaceBright = l(surfaceBright, .1f),
    )
}

/** OLED: a black page; cards keep a faint lift so they stay apart from it. */
private fun androidx.compose.material3.ColorScheme.oled(): androidx.compose.material3.ColorScheme = copy(
    background = Color.Black, surface = Color.Black, surfaceDim = Color.Black, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = androidx.compose.ui.graphics.lerp(Color.Black, surfaceContainerLow, .5f),
    surfaceContainer = androidx.compose.ui.graphics.lerp(Color.Black, surfaceContainer, .6f),
)

/** Re-tints everything inside with another accent, used by the player for the colour of the cover. */
@Composable
fun AccentScope(accent: Color?, content: @Composable () -> Unit) {
    val base = LocalRostoColors.current
    if (accent == null) {
        content()
        return
    }
    val colors = remember(base, accent) {
        base.copy(accent = accent, onAccent = Palette.onColor(accent), accentText = Palette.readableOn(accent, base.background))
    }
    CompositionLocalProvider(LocalRostoColors provides colors) {
        MaterialTheme(colorScheme = materialScheme(colors), motionScheme = MaterialTheme.motionScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, ) { CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides PressIndication, content = content) }
    }
}

/** Hue and saturation moved on the accent, lightness kept: gives the secondary and tertiary roles their own colour. */
private fun shifted(base: Color, hueDelta: Float, saturation: Float): Color {
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(base.toArgb(), hsl)
    hsl[0] = (hsl[0] + hueDelta + 360f) % 360f
    hsl[1] = (hsl[1] * saturation).coerceIn(0f, 1f)
    return Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
}

/**
 * The 26 Material 3 colour roles (color-roles.md) from the app's palette: primary, a calmer secondary, a
 * tertiary turned 60 degrees, the five surface containers stepped from the page up, and the inverse roles
 * the snackbar uses.
 */
private fun materialScheme(c: RostoColors): androidx.compose.material3.ColorScheme {
    val base = if (c.isDark) darkColorScheme() else lightColorScheme()
    val secondary = shifted(c.accent, 0f, 0.45f)
    val tertiary = shifted(c.accent, 60f, 0.85f)
    val amount = if (c.isDark) 0.30f else 0.26f
    val secondaryContainer = Palette.tint(c.surfaceAlt, secondary, amount)
    val tertiaryContainer = Palette.tint(c.surfaceAlt, tertiary, amount)
    val errorContainer = Palette.tint(c.card, c.danger, amount)
    return base.copy(
        primary = c.accent, onPrimary = c.onAccent,
        primaryContainer = c.accentContainer, onPrimaryContainer = c.onAccentContainer,
        secondary = secondary, onSecondary = Palette.onColor(secondary),
        secondaryContainer = secondaryContainer, onSecondaryContainer = c.onAccentContainer,
        tertiary = tertiary, onTertiary = Palette.onColor(tertiary),
        tertiaryContainer = tertiaryContainer, onTertiaryContainer = c.onAccentContainer,
        error = c.danger, onError = Palette.onColor(c.danger),
        errorContainer = errorContainer, onErrorContainer = c.textPrimary,
        background = c.background, onBackground = c.textPrimary,
        surface = c.card, onSurface = c.textPrimary,
        surfaceVariant = c.surfaceAlt, onSurfaceVariant = c.textSecondary,
        surfaceContainerLowest = c.background,
        surfaceContainerLow = c.card,
        surfaceContainer = Palette.tint(c.card, c.surfaceAlt, 0.5f),
        surfaceContainerHigh = c.surfaceAlt,
        surfaceContainerHighest = Palette.tint(c.surfaceAlt, c.textPrimary, 0.06f),
        outline = c.textMuted, outlineVariant = c.hairline,
        inverseSurface = c.textPrimary, inverseOnSurface = c.background,
        inversePrimary = Palette.readableOn(c.accent, c.textPrimary),
    )
}

/** All 30 text styles of the Material 3 scale, in the app's font: Material's own components read these. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
private fun materialType(): Typography {
    val m = Typography()
    fun TextStyle.j(tabular: Boolean = false) = copy(fontFamily = GoogleSansFlex, fontFeatureSettings = if (tabular) "tnum" else null)
    return m.copy(
        displayLarge = m.displayLarge.j(), displayMedium = m.displayMedium.j(), displaySmall = m.displaySmall.j(),
        headlineLarge = m.headlineLarge.j(), headlineMedium = m.headlineMedium.j(), headlineSmall = m.headlineSmall.j(),
        titleLarge = m.titleLarge.j(), titleMedium = m.titleMedium.j(), titleSmall = m.titleSmall.j(),
        bodyLarge = m.bodyLarge.j(), bodyMedium = m.bodyMedium.j(), bodySmall = m.bodySmall.j(),
        labelLarge = m.labelLarge.j(true), labelMedium = m.labelMedium.j(true), labelSmall = m.labelSmall.j(true),
        displayLargeEmphasized = m.displayLargeEmphasized.j(), displayMediumEmphasized = m.displayMediumEmphasized.j(),
        displaySmallEmphasized = m.displaySmallEmphasized.j(), headlineLargeEmphasized = m.headlineLargeEmphasized.j(),
        headlineMediumEmphasized = m.headlineMediumEmphasized.j(), headlineSmallEmphasized = m.headlineSmallEmphasized.j(),
        titleLargeEmphasized = m.titleLargeEmphasized.j(), titleMediumEmphasized = m.titleMediumEmphasized.j(),
        titleSmallEmphasized = m.titleSmallEmphasized.j(), bodyLargeEmphasized = m.bodyLargeEmphasized.j(),
        bodyMediumEmphasized = m.bodyMediumEmphasized.j(), bodySmallEmphasized = m.bodySmallEmphasized.j(),
        labelLargeEmphasized = m.labelLargeEmphasized.j(true), labelMediumEmphasized = m.labelMediumEmphasized.j(true),
        labelSmallEmphasized = m.labelSmallEmphasized.j(true),
    )
}

/** The Material 3 corner scale (shape.md): 4, 8, 12, 16, 20, 28, 32 and 48 dp. */
private fun materialShapes() = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(48.dp),
)

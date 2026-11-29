@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rostomusic.app.core.design

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette as ColorPalette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The colour of a picture's lower edge, where it fades into the page (Apple Music style).
 * Returns [fallback] while loading or when there is no picture.
 */
@Composable
fun rememberCoverTone(model: Any?, fallback: Color, alternative: Any? = null): Color {
    val context = LocalContext.current
    // A page seen before opens straight in its colour; only the first visit fades in (400 ms).
    val cached = model?.let { ToneCache[it] } ?: alternative?.let { ToneCache[it] }
    val tone by produceState(cached, model) {
        if (cached != null || model == null) return@produceState
        // [alternative] is tried when [model] has no picture (an album without Android album art).
        value = measureCoverTone(context, model) ?: alternative?.let { measureCoverTone(context, it) }
    }
    // The measured colour is the seed of the cover's Material scheme; the page itself takes the
    // scheme's primary container (the same role as the pills), so every coloured screen follows one logic.
    val dark = Rosto.colors.isDark
    if (cached != null) return pageBackground(cached, dark)
    val reduce = LocalReduceMotion.current
    val target = tone?.let { pageBackground(it, dark) } ?: fallback
    val animated by animateColorAsState(target, if (reduce) tween(0) else MaterialTheme.motionScheme.slowEffectsSpec(), label = "tone")
    return animated
}

/**
 * The one colour measurement of the app: the seed colour of the picture [model], as Material picks it
 * from an image (Celebi quantizer, then Material's score). Pills, cards, pages, the player and the
 * mini-player all read it from here, measured once on the same 160 px copy, so a cover gives the
 * same colour everywhere. The small picture also serves as the banner's instant placeholder.
 */
suspend fun measureCoverTone(context: android.content.Context, model: Any): Color? {
    ToneCache[model]?.let { return it }
    return withContext(Dispatchers.IO) {
        val request = ImageRequest.Builder(context).data(model).allowHardware(false).size(160).build()
        val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
        synchronized(TopCache) {
            bitmap?.let(::edgeColor)?.also { TopCache.last?.let { top -> TopCache[model] = top } }
        }
    }?.also { ToneCache[model] = it }
}

/** Edge colours already measured, by picture, for the life of the process. */
private object ToneCache {
    private val map = object : LinkedHashMap<Any, Color>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Color>?) = size > 200
    }
    @Synchronized operator fun get(key: Any): Color? = map[key]
    @Synchronized operator fun set(key: Any, value: Color) { map[key] = value }
}

/**
 * Material's content-based source colour: the picture reduced to 128 colours by the Celebi
 * quantizer, then ranked by Material's score (chroma, share of the picture, hue diversity).
 * A picture with no colourful area (black and white) falls back to its most common colour.
 */
private fun edgeColor(bitmap: Bitmap): Color? = runCatching {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    TopCache.last = topColor(pixels, w, h)
    seedFromPixels(pixels)
}.getOrNull()

/** Seed colour of a picture given as ARGB pixels (see [edgeColor]). */
internal fun seedFromPixels(pixels: IntArray): Color? {
    val quantized = com.materialkolor.quantize.QuantizerCelebi.quantize(pixels, 128)
    val dominant = quantized.maxByOrNull { it.value }?.key ?: return null
    // A dark or grey cover where colour is only a small spot (a title, a logo) keeps its real look:
    // its seed is a near-grey at the picture's mean tone, so its scheme follows that tone (see SchemeCache).
    val total = quantized.values.sum().toFloat().coerceAtLeast(1f)
    var colourful = 0f
    var tone = 0.0
    for ((argb, count) in quantized) {
        val hct = com.materialkolor.hct.Hct.fromInt(argb)
        if (hct.chroma >= COLOURFUL_CHROMA) colourful += count
        tone += hct.tone * count
    }
    if (colourful / total < COLOURFUL_SHARE) {
        val hue = com.materialkolor.hct.Hct.fromInt(dominant).hue
        return Color(com.materialkolor.hct.Hct.from(hue, NEUTRAL_CHROMA, tone / total).toInt())
    }
    return Color(com.materialkolor.score.Score.score(quantized, 1, dominant, true).first())
}

/** Chroma from which a cluster counts as colour, and the share of the picture colour must cover. */
private const val COLOURFUL_CHROMA = 20.0
private const val COLOURFUL_SHARE = 0.2f
/** Seeds at or under this chroma are neutral covers (grey, black, white). */
private const val NEUTRAL_CHROMA = 6.0
internal fun isNeutralSeed(seed: Color) = com.materialkolor.hct.Hct.fromInt(seed.toArgb()).chroma <= NEUTRAL_CHROMA + 2.0

/** Mean colour of the top eighth of a picture (under the player's top bar). */
private fun topColor(pixels: IntArray, w: Int, h: Int): Color {
    val rows = (h / 8).coerceAtLeast(1)
    var r = 0L; var g = 0L; var b = 0L
    for (i in 0 until rows * w) { val p = pixels[i]; r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF }
    val n = (rows * w).toLong()
    return Color((r / n).toInt(), (g / n).toInt(), (b / n).toInt())
}

/** Top colours already measured, by picture. */
private object TopCache {
    @Volatile var last: Color? = null
    private val map = object : LinkedHashMap<Any, Color>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Color>?) = size > 200
    }
    @Synchronized operator fun get(key: Any): Color? = map[key]
    @Synchronized operator fun set(key: Any, value: Color) { map[key] = value }
}

/**
 * Ink for icons and text drawn over the top of the picture [model] (under the light scrim):
 * white or dark, whichever has the higher contrast there. Null until the picture is measured.
 */
@Composable
fun rememberCoverTopInk(model: Any?, scrimAlpha: Float): Color? {
    val context = LocalContext.current
    val top by produceState(model?.let { TopCache[it] }, model) {
        if (model == null) { value = null; return@produceState }
        if (value == null) { measureCoverTone(context, model); value = TopCache[model] }
    }
    val under = top?.let { Color.Black.copy(alpha = scrimAlpha).compositeOver(it) } ?: return null
    val light = Color.White
    val dark = Color(0xFF1B1B1F)
    return if (Palette.contrast(light, under) >= Palette.contrast(dark, under)) light else dark
}

/** Material scheme of a cover, built from its seed colour (Tonal Spot), remembered per seed and theme. */
private object SchemeCache {
    private val map = object : LinkedHashMap<Pair<Int, Boolean>, androidx.compose.material3.ColorScheme>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Int, Boolean>, androidx.compose.material3.ColorScheme>?) = size > 120
    }
    /** Page background of a scheme -> the scheme, so [toneColors] finds the exact roles again. */
    private val byBackground = object : LinkedHashMap<Pair<Int, Boolean>, androidx.compose.material3.ColorScheme>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Int, Boolean>, androidx.compose.material3.ColorScheme>?) = size > 120
    }
    @Synchronized fun scheme(seed: Color, dark: Boolean) = map.getOrPut(seed.toArgb() to dark) {
        // Tonal Spot (Material's default dynamic scheme, the one PixelPlayer uses): a calm primary
        // container for the page, clear primary and tertiary for the controls.
        if (isNeutralSeed(seed)) {
            // Grey, black or white cover: a neutral scheme on the cover's own side of light,
            // so a black cover gives a dark page even in the light theme (and a white one a light page).
            // The page keeps the cover's own tone (pulled into a readable band) and almost no chroma.
            val hct = com.materialkolor.hct.Hct.fromInt(seed.toArgb())
            val coverDark = hct.tone < 50.0
            val pageTone = if (coverDark) hct.tone.coerceIn(6.0, 30.0) else hct.tone.coerceIn(70.0, 96.0)
            com.materialkolor.dynamicColorScheme(seedColor = seed, isDark = coverDark, isAmoled = false, style = com.materialkolor.PaletteStyle.Neutral).copy(
                primaryContainer = Color(com.materialkolor.hct.Hct.from(hct.hue, 2.0, pageTone).toInt()),
                onPrimaryContainer = Color(com.materialkolor.hct.Hct.from(hct.hue, 2.0, if (coverDark) 92.0 else 10.0).toInt()),
                // Primary (the player's previous/next) kept at 3:1 against the page, whatever its tone.
                primary = Color(com.materialkolor.hct.Hct.from(hct.hue, 4.0, if (coverDark) 80.0 else 30.0).toInt()),
                onPrimary = Color(com.materialkolor.hct.Hct.from(hct.hue, 4.0, if (coverDark) 20.0 else 100.0).toInt()),
            )
        } else {
            com.materialkolor.dynamicColorScheme(seedColor = seed, isDark = dark, isAmoled = false, style = com.materialkolor.PaletteStyle.TonalSpot)
        }
    }.also { byBackground[it.primaryContainer.toArgb() to dark] = it; bySurface[it.surface.toArgb() to dark] = it }
    @Synchronized fun forBackground(bg: Color, dark: Boolean) = byBackground[bg.toArgb() to dark]
    /** Surface of a scheme -> the scheme: pages drawn on the cover's surface (not the player). */
    private val bySurface = object : LinkedHashMap<Pair<Int, Boolean>, androidx.compose.material3.ColorScheme>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<Int, Boolean>, androidx.compose.material3.ColorScheme>?) = size > 120
    }
    @Synchronized fun forSurface(bg: Color, dark: Boolean) = bySurface[bg.toArgb() to dark]
}

/**
 * The surface of the cover scheme behind [tone] (a page colour from [rememberCoverTone]): pages other
 * than the player sit on it, so [ToneScope] gives them the plain Material surface roles.
 */
fun pageSurface(tone: Color, dark: Boolean): Color = (SchemeCache.forBackground(tone, dark) ?: coverScheme(tone, dark)).surface

/** The app colours on a page drawn on a cover scheme's surface: every colour is a Material role. */
fun surfaceColors(base: RostoColors, s: androidx.compose.material3.ColorScheme): RostoColors = base.copy(
    background = s.surface,
    card = s.surfaceContainerLow,
    surfaceAlt = s.surfaceContainerHighest,
    textPrimary = s.onSurface,
    textSecondary = s.onSurfaceVariant,
    textMuted = s.onSurfaceVariant,
    hairline = s.outlineVariant,
    accent = s.primary,
    onAccent = s.onPrimary,
    accentText = s.primary,
    accentContainer = s.secondaryContainer,
    onAccentContainer = s.onSecondaryContainer,
    isDark = s.surface.luminance() < 0.4f,
)

/** Material scheme of a cover colour [seed]. */
fun coverScheme(seed: Color, dark: Boolean): androidx.compose.material3.ColorScheme = SchemeCache.scheme(seed, dark)

/** Background of a page coloured by a cover: the primary container of the cover's scheme. */
fun pageBackground(seed: Color, dark: Boolean): Color = coverScheme(seed, dark).primaryContainer

/**
 * The app colours over a page coloured by a cover ([bg], see [pageBackground]), from the cover's
 * Material roles: text in on-primary-container (86 % for the quieter lines, 4.5:1 kept), cards and
 * pills as layers of that ink, accent in primary. During a colour fade [bg] is in between two
 * pages; it then seeds its own scheme.
 */
fun toneColors(base: RostoColors, bg: Color): RostoColors =
    toneColors(base, SchemeCache.forBackground(bg, base.isDark) ?: coverScheme(bg, base.isDark), bg)

/** The same mapping from a scheme already in hand (the player's faded scheme): no scheme is built here. */
fun toneColors(base: RostoColors, s: androidx.compose.material3.ColorScheme, bg: Color = s.primaryContainer): RostoColors {
    val ink = s.onPrimaryContainer
    val accentText = if (Palette.contrast(s.primary, bg) >= 4.5f) s.primary else ink
    return base.copy(
        background = bg,
        card = ink.copy(alpha = 0.08f).compositeOver(bg),
        surfaceAlt = ink.copy(alpha = 0.12f).compositeOver(bg),
        textPrimary = ink,
        textSecondary = quietInk(ink, bg).compositeOver(bg),
        textMuted = quietInk(ink, bg).compositeOver(bg),
        hairline = ink.copy(alpha = 0.10f),
        accent = s.primary,
        onAccent = s.onPrimary,
        accentText = accentText,
        accentContainer = ink.copy(alpha = 0.14f).compositeOver(bg),
        onAccentContainer = ink,
        isDark = bg.luminance() < 0.4f,
    )
}

/** The Material scheme of the cover that tints the current page (null outside a [ToneScope]). */
val LocalToneScheme = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.material3.ColorScheme?> { null }

/** The player's page: drawn on the cover scheme [scheme] (see [rememberPlayerScheme]), page in its primary container. */
@Composable
fun ToneScope(scheme: androidx.compose.material3.ColorScheme, content: @Composable () -> Unit) {
    val base = LocalRostoColors.current
    val colors = remember(base, scheme) { toneColors(base, scheme) }
    CompositionLocalProvider(LocalRostoColors provides colors, LocalToneScheme provides scheme) {
        MaterialTheme(colorScheme = MaterialTheme.colorScheme, motionScheme = MaterialTheme.motionScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, ) { CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides PressIndication, content = content) }
    }
}

/**
 * The player's cover scheme for the picture [model], with [fallback] as page while there is none.
 * When the picture changes, the two schemes are built once each and every role moves from one to the
 * other on a single animation, Material's slow effects spring (a full-screen colour change, no
 * overshoot). A change during the fade starts from the colours on screen.
 */
@Composable
fun rememberPlayerScheme(model: Any?, fallback: Color): androidx.compose.material3.ColorScheme {
    val context = LocalContext.current
    val dark = Rosto.colors.isDark
    val reduce = LocalReduceMotion.current
    val spec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    // No picture: the page keeps [fallback], with the roles of the scheme it seeds.
    val none = remember(fallback, dark) { (SchemeCache.forBackground(fallback, dark) ?: coverScheme(fallback, dark)).copy(primaryContainer = fallback) }
    val known = model?.let { ToneCache[it] }?.let { coverScheme(it, dark) }
    // The scheme on screen stays until the next one is ready (measured off the main thread).
    val target by produceState(known ?: none, model, none) {
        value = known ?: model?.let { m -> measureCoverTone(context, m)?.let { withContext(Dispatchers.Default) { coverScheme(it, dark) } } } ?: none
    }
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(target) {
        if (target === to) return@LaunchedEffect
        from = lerpScheme(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, if (reduce) androidx.compose.animation.core.snap() else spec)
    }
    val f = progress.value
    return if (f >= 1f) to else lerpScheme(from, to, f)
}

/** Builds the cover scheme of [model] ahead of time (the next and previous songs), so a change fades at once. */
suspend fun prepareCoverScheme(context: android.content.Context, model: Any, dark: Boolean) {
    measureCoverTone(context, model)?.let { withContext(Dispatchers.Default) { coverScheme(it, dark) } }
}

/** Every role of [a] moved toward [b] by [f]. */
private fun lerpScheme(a: androidx.compose.material3.ColorScheme, b: androidx.compose.material3.ColorScheme, f: Float): androidx.compose.material3.ColorScheme {
    if (f <= 0f) return a
    if (f >= 1f) return b
    fun l(x: Color, y: Color) = androidx.compose.ui.graphics.lerp(x, y, f)
    return a.copy(
        primary = l(a.primary, b.primary), onPrimary = l(a.onPrimary, b.onPrimary),
        primaryContainer = l(a.primaryContainer, b.primaryContainer), onPrimaryContainer = l(a.onPrimaryContainer, b.onPrimaryContainer),
        inversePrimary = l(a.inversePrimary, b.inversePrimary),
        secondary = l(a.secondary, b.secondary), onSecondary = l(a.onSecondary, b.onSecondary),
        secondaryContainer = l(a.secondaryContainer, b.secondaryContainer), onSecondaryContainer = l(a.onSecondaryContainer, b.onSecondaryContainer),
        tertiary = l(a.tertiary, b.tertiary), onTertiary = l(a.onTertiary, b.onTertiary),
        tertiaryContainer = l(a.tertiaryContainer, b.tertiaryContainer), onTertiaryContainer = l(a.onTertiaryContainer, b.onTertiaryContainer),
        background = l(a.background, b.background), onBackground = l(a.onBackground, b.onBackground),
        surface = l(a.surface, b.surface), onSurface = l(a.onSurface, b.onSurface),
        surfaceVariant = l(a.surfaceVariant, b.surfaceVariant), onSurfaceVariant = l(a.onSurfaceVariant, b.onSurfaceVariant),
        surfaceTint = l(a.surfaceTint, b.surfaceTint),
        inverseSurface = l(a.inverseSurface, b.inverseSurface), inverseOnSurface = l(a.inverseOnSurface, b.inverseOnSurface),
        error = l(a.error, b.error), onError = l(a.onError, b.onError),
        errorContainer = l(a.errorContainer, b.errorContainer), onErrorContainer = l(a.onErrorContainer, b.onErrorContainer),
        outline = l(a.outline, b.outline), outlineVariant = l(a.outlineVariant, b.outlineVariant), scrim = l(a.scrim, b.scrim),
        surfaceBright = l(a.surfaceBright, b.surfaceBright), surfaceDim = l(a.surfaceDim, b.surfaceDim),
        surfaceContainer = l(a.surfaceContainer, b.surfaceContainer),
        surfaceContainerHigh = l(a.surfaceContainerHigh, b.surfaceContainerHigh), surfaceContainerHighest = l(a.surfaceContainerHighest, b.surfaceContainerHighest),
        surfaceContainerLow = l(a.surfaceContainerLow, b.surfaceContainerLow), surfaceContainerLowest = l(a.surfaceContainerLowest, b.surfaceContainerLowest),
        primaryFixed = l(a.primaryFixed, b.primaryFixed), primaryFixedDim = l(a.primaryFixedDim, b.primaryFixedDim),
        onPrimaryFixed = l(a.onPrimaryFixed, b.onPrimaryFixed), onPrimaryFixedVariant = l(a.onPrimaryFixedVariant, b.onPrimaryFixedVariant),
        secondaryFixed = l(a.secondaryFixed, b.secondaryFixed), secondaryFixedDim = l(a.secondaryFixedDim, b.secondaryFixedDim),
        onSecondaryFixed = l(a.onSecondaryFixed, b.onSecondaryFixed), onSecondaryFixedVariant = l(a.onSecondaryFixedVariant, b.onSecondaryFixedVariant),
        tertiaryFixed = l(a.tertiaryFixed, b.tertiaryFixed), tertiaryFixedDim = l(a.tertiaryFixedDim, b.tertiaryFixedDim),
        onTertiaryFixed = l(a.onTertiaryFixed, b.onTertiaryFixed), onTertiaryFixedVariant = l(a.onTertiaryFixedVariant, b.onTertiaryFixedVariant),
    )
}

/** Draws [content] on a page tinted by [bg]. */
@Composable
fun ToneScope(bg: Color, content: @Composable () -> Unit) {
    val base = LocalRostoColors.current
    // A page on a cover's surface (album, artist, playlist, song info) takes the scheme's surface
    // roles and the scheme itself for Material's components; the player keeps its own mapping.
    val surfaceScheme = remember(base.isDark, bg) { SchemeCache.forSurface(bg, base.isDark) }
    val colors = remember(base, bg, surfaceScheme) { if (surfaceScheme != null) surfaceColors(base, surfaceScheme) else toneColors(base, bg) }
    val scheme = surfaceScheme ?: remember(base.isDark, bg) { SchemeCache.forBackground(bg, base.isDark) ?: coverScheme(bg, base.isDark) }
    CompositionLocalProvider(LocalRostoColors provides colors, LocalToneScheme provides scheme) {
        MaterialTheme(colorScheme = surfaceScheme ?: MaterialTheme.colorScheme, motionScheme = MaterialTheme.motionScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, ) { CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides PressIndication, content = content) }
    }
}


// ---- Pills that take the colour of their cover ----

/** Colours of a pill: its container, the text on it and the quieter text on it. */
data class PillColors(val container: Color, val content: Color, val secondary: Color, val accent: Color = content, val onAccent: Color = container)

/**
 * Container and text colours from [tone], as Material 3 roles: the cover is the seed of a content
 * scheme, the pill takes its primary container and the text its on-primary container (contrast kept
 * by the scheme). The secondary line is that ink as light as 4.5:1 allows (see [quietInk], PillColorsTest).
 */
fun pillColors(tone: Color, dark: Boolean): PillColors {
    val scheme = coverScheme(tone, dark)
    return PillColors(scheme.primaryContainer, scheme.onPrimaryContainer, quietInk(scheme.onPrimaryContainer, scheme.primaryContainer), scheme.primary, scheme.onPrimary)
}

/**
 * The colours of a pill for the cover [model]. While the picture is measured (or when [model] is null)
 * it uses [fallback]; the change fades in with the motion scheme.
 */
@Composable
fun rememberPillColors(model: Any?, fallback: PillColors): PillColors {
    val context = LocalContext.current
    val dark = Rosto.colors.isDark
    // The measured colour belongs to this [model] only: when the model changes (or goes away, as
    // when a song stops being the current one) the pill goes back to [fallback] at once.
    val tone = remember(model) { mutableStateOf(model?.let { ToneCache[it] }) }
    LaunchedEffect(model) {
        if (model != null && tone.value == null) tone.value = measureCoverTone(context, model)
    }
    val target = tone.value?.takeIf { model != null }?.let { pillColors(it, dark) } ?: fallback
    val spec = if (LocalReduceMotion.current) tween<Color>(0) else MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val container by animateColorAsState(target.container, spec, label = "pillBg")
    val content by animateColorAsState(target.content, spec, label = "pillFg")
    val secondary by animateColorAsState(target.secondary, spec, label = "pillFg2")
    val accent by animateColorAsState(target.accent, spec, label = "pillAccent")
    val onAccent by animateColorAsState(target.onAccent, spec, label = "pillOnAccent")
    return PillColors(container, content, secondary, accent, onAccent)
}

/**
 * Card whose colour comes from its cover: the picture on top melts into the card's container
 * (primary container of the cover's scheme), and the text below uses its on-container ink.
 * Material 3 card: 12 dp corners, 16 dp side padding. The whole card is one click target.
 */
@Composable
fun ToneCard(
    model: Any?,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    meta: String? = null,
    coverRatio: Float = 1f,
    textAlpha: () -> Float = { 1f },
    cover: @Composable (Modifier) -> Unit,
) {
    val c = Rosto.colors
    val colors = rememberPillColors(model, PillColors(c.card, c.textPrimary, c.textSecondary))
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    androidx.compose.foundation.layout.Column(
        modifier.pressScale(press)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .background(colors.container)
            .clickable(press, androidx.compose.foundation.LocalIndication.current, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
    ) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().aspectRatio(coverRatio)) {
            cover(Modifier.fillMaxSize())
            // The lower half of the picture fades into the card, so picture and text read as one object.
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(0.5f to Color.Transparent, 1f to colors.container),
                ),
            )
        }
        // Two lines only (title, then "artist · count"), so a narrower card keeps its proportions.
        val second = listOf(subtitle, meta.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
        androidx.compose.foundation.layout.Column(
            Modifier.fillMaxWidth().graphicsLayer { alpha = textAlpha() }.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            androidx.compose.material3.Text(title, style = Rosto.type.bodyStrong, color = colors.content, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (second.isNotEmpty()) androidx.compose.material3.Text(second, style = Rosto.type.label, color = colors.secondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}


/**
 * The quieter text colour on a cover colour: [ink] made as light as possible (86 % at most) while it
 * keeps 4.5:1 against [bg]; when the scheme leaves no margin it stays at full strength.
 */
fun quietInk(ink: Color, bg: Color): Color {
    for (alpha in floatArrayOf(0.86f, 0.9f, 0.94f)) {
        val c = ink.copy(alpha = alpha)
        if (Palette.contrast(c.compositeOver(bg), bg) >= 4.5f) return c
    }
    return ink
}

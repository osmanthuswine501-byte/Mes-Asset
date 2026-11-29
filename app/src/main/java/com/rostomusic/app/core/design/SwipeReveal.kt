package com.rostomusic.app.core.design

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * An action a swipe reveals: an icon button in its own strip beside the row. Nothing happens on
 * the swipe itself; the user taps the button. [active] shows the action's "on" state (a song
 * already in the favourites): the strip then takes primary container instead of a surface container.
 */
data class RevealAction(
    @DrawableRes val icon: Int,
    val label: String,
    val onClick: () -> Unit,
    val active: Boolean = false,
    val destructive: Boolean = false,
)

/** The key of the one row that is open in a list, so opening another closes it. */
@Composable
fun rememberRevealOpen(): MutableState<Any?> = remember { mutableStateOf(null) }

/**
 * Swipe to reveal (Material list interaction, as in the Material card demo): dragging the row
 * slides it aside and uncovers a strip with one icon button; the row stays open until the button
 * is tapped, another row is opened, or the row is dragged back. Swiping towards the end reveals
 * [start] (on the start edge), towards the start reveals [end]. The row's own taps keep working.
 * Accessibility: the same actions must be offered as custom actions on the row (callers do it).
 */
@Composable
fun SwipeReveal(
    key: Any,
    open: MutableState<Any?>,
    modifier: Modifier = Modifier,
    start: RevealAction? = null,
    end: RevealAction? = null,
    stripWidth: Dp = 80.dp,
    corner: Dp = Radius.image,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val max = with(density) { stripWidth.toPx() }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val spatial = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    // Automatic closes (another row opening, tap on the strip) jump straight to the end
    // when motion is reduced; the finger-driven drag itself is untouched.
    val reduceMotion = LocalReduceMotion.current
    val closeSpec = if (reduceMotion) snap<Float>() else spatial
    // Another row opened (or the list scrolled, which clears [open]): this one closes.
    LaunchedEffect(open.value) { if (open.value != key && offset.value != 0f) offset.animateTo(0f, closeSpec) }

    fun settle(target: Float) {
        scope.launch { offset.animateTo(target, closeSpec) }
        open.value = if (target == 0f) (if (open.value == key) null else open.value) else key
    }

    // Clipped: in a grid the card slides inside its own cell, never over its neighbour.
    Box(modifier.clipToBounds()) {
        val shown = offset.value
        val towardsEnd = if (rtl) shown < 0f else shown > 0f
        val action = if (shown == 0f) null else if (towardsEnd) start else end
        if (action != null) {
            val width = with(density) { kotlin.math.abs(shown).toDp() }
            Box(
                Modifier.matchParentSize(),
                contentAlignment = if (towardsEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                RevealStrip(action, Modifier.width(width).fillMaxHeight(), corner) {
                    action.onClick()
                    scope.launch { delay(300); offset.animateTo(0f, closeSpec); if (open.value == key) open.value = null }
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .pointerInput(start != null, end != null, rtl) {
                    val lo = if ((if (rtl) start else end) != null) -max else 0f
                    val hi = if ((if (rtl) end else start) != null) max else 0f
                    detectHorizontalDragGestures(
                        onDragStart = { if (open.value != key) open.value = key },
                        onDragEnd = {
                            val v = offset.value
                            settle(if (v > hi / 2 && hi > 0f) hi else if (v < lo / 2 && lo < 0f) lo else 0f)
                        },
                        onDragCancel = { settle(0f) },
                    ) { change, dx ->
                        change.consume()
                        scope.launch { offset.snapTo((offset.value + dx).coerceIn(lo, hi)) }
                    }
                },
        ) { content() }
    }
}

/** The uncovered strip: surface container highest at rest, primary container when the action is on, error for removal. */
@Composable
private fun RevealStrip(action: RevealAction, modifier: Modifier, corner: Dp, onTap: () -> Unit) {
    val s = LocalToneScheme.current ?: MaterialTheme.colorScheme
    val (bg, ink) = when {
        action.destructive -> s.error to s.onError
        action.active -> s.primaryContainer to s.onPrimaryContainer
        else -> s.surfaceContainerHighest to s.onSurfaceVariant
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(bg), contentAlignment = Alignment.Center) {
        IconBtn(action.icon, action.label, onTap, tint = ink, iconSize = 24.dp)
    }
}


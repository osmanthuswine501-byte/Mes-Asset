@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.rostomusic.app.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * The app's state layer (Material 3: pressed 10 %, focused 10 %, hovered 8 %): the element darkens slightly
 * inside its own bounds. Replaces Material's ripple, whose large circles spilled over the bar and the rows.
 * A keyboard, D-pad or Android Auto focus also draws a 3 dp ring, so the focused element is always visible.
 * Effects springs of the Expressive scheme (fast in, default out), no overshoot.
 */
object PressIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource)
    override fun hashCode(): Int = -0x5eed
    override fun equals(other: Any?): Boolean = other === this
}

private class PressNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    /** 0 to 1, the share of the 10 % state layer that is shown. */
    private val level = Animatable(0f)
    private val ring = Animatable(0f)
    private var pressed = false
    private var hovered = false
    private var focused = false

    // md.sys.motion.spring.fast.effects (1.0 / 3800) and default.effects (1.0 / 1600).
    private val fastEffects = spring<Float>(dampingRatio = 1f, stiffness = 3800f, visibilityThreshold = 0.001f)
    private val defaultEffects = spring<Float>(dampingRatio = 1f, stiffness = 1600f, visibilityThreshold = 0.001f)

    override fun onAttach() {
        // Reduced motion: the state layer and focus ring jump straight to their end value.
        val reduceMotion = currentValueOf(LocalReduceMotion)
        coroutineScope.launch {
            source.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> pressed = true
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                    is HoverInteraction.Enter -> hovered = true
                    is HoverInteraction.Exit -> hovered = false
                    is FocusInteraction.Focus -> focused = true
                    is FocusInteraction.Unfocus -> focused = false
                    else -> return@collect
                }
                val target = if (pressed || focused) 1f else if (hovered) 0.8f else 0f
                if (reduceMotion) {
                    launch { level.snapTo(target) }
                    launch { ring.snapTo(if (focused) 1f else 0f) }
                } else {
                    launch { level.animateTo(target, if (target > level.value) fastEffects else defaultEffects) }
                    launch { ring.animateTo(if (focused) 1f else 0f, if (focused) fastEffects else defaultEffects) }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val colors = currentValueOf(LocalRostoColors)
        val v = level.value
        if (v > 0f) drawRect(colors.textPrimary.copy(alpha = 0.10f * v))
        val r = ring.value
        if (r > 0f) {
            val width = 3.dp.toPx()
            inset(width / 2) { drawRect(colors.accentText.copy(alpha = r), style = Stroke(width)) }
        }
    }
}

/**
 * Press feedback for buttons, chips, tiles and covers: the element shrinks to 0.94 while held, with a light tick, and springs
 * back (fast spatial spring of the motion scheme). Put it first in the chain so the background scales too,
 * and pass the same [source] to the element's `clickable`. Reduced motion keeps only the state layer.
 */
fun Modifier.pressScale(source: InteractionSource): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    // A light tick on every press, as the element gives.
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val haptics = LocalHapticsEnabled.current
    androidx.compose.runtime.LaunchedEffect(pressed) {
        if (pressed && haptics) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
    }
    val scale by androidx.compose.animation.core.animateFloatAsState(
        if (pressed && !reduce) 0.94f else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "press",
    )
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** A clickable that also scales on press (see [pressScale]). */
fun Modifier.pressClickable(enabled: Boolean = true, role: Role? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    pressScale(source).clickable(source, LocalIndication.current, enabled = enabled, role = role, onClick = onClick)
}

/**
 * Material 3 Expressive shape morph: the corner starts at [rest] and springs to [pressed] while the
 * element is held or [selected], then back (fast spatial spring). Fully round buttons become soft squares.
 * Reduced motion jumps straight to the end value.
 */
@androidx.compose.runtime.Composable
fun morphCorner(
    source: InteractionSource,
    rest: androidx.compose.ui.unit.Dp = Radius.disc,
    pressed: androidx.compose.ui.unit.Dp = Radius.morph,
    selected: Boolean = false,
): androidx.compose.ui.unit.Dp {
    val down by source.collectIsPressedAsState()
    val reduce = LocalReduceMotion.current
    val target = if (down || selected) pressed else rest
    val corner by androidx.compose.animation.core.animateDpAsState(
        target,
        if (reduce) androidx.compose.animation.core.snap() else MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "morphCorner",
    )
    return corner.coerceAtLeast(0.dp)
}

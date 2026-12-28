/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.leveragers

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow

// Element Web's `lv-frappe` animation: dots 6 dp wide, 10 dp apart, a wave every 1.33 s that lifts, enlarges and
// darkens each dot in turn. The dots stay still when the animations are turned off.
private const val DOTS_PERIOD_MILLIS = 1330
private val dotPeaks = listOf(0.5f, 2f / 3f, 5f / 6f)
private val restingOpacities = listOf(0.35f, 0.6f, 0.85f)

@Composable
fun TypingDots(
    modifier: Modifier = Modifier,
    size: Dp = 6.dp,
    color: Color = ElementTheme.colors.textPrimary,
) {
    val phase = if (rememberAnimationsEnabled()) {
        rememberInfiniteTransition(label = "typingDots").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(DOTS_PERIOD_MILLIS, easing = LinearEasing), RepeatMode.Restart),
            label = "typingDotsPhase",
        )
    } else {
        null
    }
    val liftDistance = with(LocalDensity.current) { 1.5.dp.toPx() }
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { index ->
            Box(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        val currentPhase = phase?.value
                        if (currentPhase == null) {
                            alpha = restingOpacities[index]
                        } else {
                            val lift = lift(currentPhase, dotPeaks[index])
                            alpha = 0.45f + 0.55f * lift
                            scaleX = 1 + 0.25f * lift
                            scaleY = scaleX
                            translationY = liftDistance * (0.5f - lift)
                        }
                    }
                    .background(color, CircleShape)
            )
        }
    }
}

/** `false` when the person turned the animations off. */
@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/** How far a dot is in its wave, from 0 (resting) to 1 (top), matching the keyframes of Element Web. */
private fun lift(phase: Float, peak: Float): Float {
    val distance = abs(phase - peak).let { min(it, 1 - it) }
    return ((1 + cos(2 * PI * distance)) / 2).pow(1.5).toFloat()
}

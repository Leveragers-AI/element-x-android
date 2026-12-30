/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.leveragers

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Leveragers: a sentence about an agent at work comes out of a light blur and goes back into it, as on Element Web and iOS. */
object SentenceTransition {
    const val ENTER_MILLIS = 380
    const val LEAVE_MILLIS = 170
    val enterEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val enterOffset = 3.dp
    val leaveOffset = (-2).dp
}

private val hiddenBlur = 4.dp

/**
 * @param offset where the sentence is when it is hidden.
 * @param visibility from 0, hidden, to 1; read while drawing only.
 */
fun Modifier.sentenceVisibility(offset: Dp, visibility: () -> Float): Modifier = graphicsLayer {
    val hidden = 1 - visibility()
    alpha = 1 - hidden
    translationY = offset.toPx() * hidden
    // Nothing is blurred before Android 12.
    val blur = hiddenBlur.toPx() * hidden
    renderEffect = if (blur > 0) BlurEffect(blur, blur, TileMode.Decal) else null
}

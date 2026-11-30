/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.htmlrenderer.api.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.htmlrenderer.api.HtmlMessageParser.Companion.LINK_ANNOTATION_TAG

/**
 * Leveragers: the look of formatted messages, matching the message styles of our Element Web `config.json` (v11), as
 * in the iOS app (LeveragersMessageFormatting.swift). Navy ink at the web's opacities in the light theme, Element's
 * colours otherwise.
 */
internal object LeveragersMessageStyle {
    /** Links in our own bubbles are blue, as on the web; elsewhere they keep the navy text colour. */
    @Composable
    @ReadOnlyComposable
    fun linkColor(isOutgoing: Boolean): Color = if (isOutgoing && ElementTheme.isLightTheme) {
        Color(0xFF2E4A8A)
    } else {
        ElementTheme.colors.textLinkExternal
    }

    /** Links are underlined so that they stand out from the text: a grey line, or a blue one in our own bubbles. */
    @Composable
    @ReadOnlyComposable
    fun linkUnderlineColor(isOutgoing: Boolean): Color = when {
        !ElementTheme.isLightTheme -> ElementTheme.colors.textLinkExternal
        isOutgoing -> linkColor(isOutgoing = true)
        else -> Color(0xFF0A0A0A).copy(alpha = 0.4f)
    }
}

/**
 * Leveragers: draws a line under each link ([LINK_ANNOTATION_TAG]) range, in a colour of its own, which the text
 * decoration of Compose can't do. A link that wraps across several lines gets one line per line.
 */
internal fun Modifier.drawLinkUnderlines(
    text: AnnotatedString,
    layoutResult: State<TextLayoutResult?>,
    color: Color,
): Modifier = drawBehind {
    val layout = layoutResult.value ?: return@drawBehind
    val linkRanges = text.getStringAnnotations(LINK_ANNOTATION_TAG, 0, text.length)
    if (linkRanges.isEmpty()) return@drawBehind
    val thickness = 1.dp.toPx()
    val offset = 2.dp.toPx()
    linkRanges.forEach { range ->
        val firstLine = layout.getLineForOffset(range.start)
        val lastLine = layout.getLineForOffset(range.end)
        for (line in firstLine..lastLine) {
            val lineStart = maxOf(range.start, layout.getLineStart(line))
            val lineEnd = minOf(range.end, layout.getLineEnd(line, visibleEnd = true))
            if (lineEnd <= lineStart) continue
            val startX = layout.getHorizontalPosition(lineStart, usePrimaryDirection = true)
            val endPosition = layout.getHorizontalPosition(lineEnd, usePrimaryDirection = true)
            val endX = if (line < lastLine && endPosition == 0f) layout.getLineRight(line) else endPosition
            val y = layout.getLineBaseline(line) + offset
            drawLine(
                color = color,
                start = Offset(minOf(startX, endX), y),
                end = Offset(maxOf(startX, endX), y),
                strokeWidth = thickness,
            )
        }
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.htmlrenderer.api.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.htmlrenderer.api.BlockNode
import io.element.android.libraries.htmlrenderer.api.CodeBlockNode
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.HeaderNode
import io.element.android.libraries.htmlrenderer.api.HorizontalRuleNode
import io.element.android.libraries.htmlrenderer.api.HtmlMessageParser.Companion.LINK_ANNOTATION_TAG
import io.element.android.libraries.htmlrenderer.api.ListNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import io.element.android.libraries.htmlrenderer.api.QuoteNode
import io.element.android.libraries.htmlrenderer.api.TableCellNode
import io.element.android.libraries.htmlrenderer.api.TableNode
import kotlinx.collections.immutable.ImmutableList

/**
 * Leveragers: the look of formatted messages, matching the message styles of our Element Web `config.json` (v11), as
 * in the iOS app (LeveragersMessageFormatting.swift). Navy ink at the web's opacities in the light theme, Element's
 * colours otherwise.
 */
internal object LeveragersMessageStyle {
    private val navy = Color(0xFF0F1627)

    @Composable
    @ReadOnlyComposable
    private fun lightOnly(light: Color, otherwise: Color): Color = if (ElementTheme.isLightTheme) light else otherwise

    @Composable
    @ReadOnlyComposable
    fun codeBlockBackground(): Color = lightOnly(Color.White, ElementTheme.colors.bgSubtleSecondary)

    @Composable
    @ReadOnlyComposable
    fun codeBlockBorder(): Color = lightOnly(navy.copy(alpha = 0.1f), ElementTheme.colors.borderInteractiveSecondary)

    @Composable
    @ReadOnlyComposable
    fun codeBlockLabel(): Color = lightOnly(navy.copy(alpha = 0.5f), ElementTheme.colors.textSecondary)

    @Composable
    @ReadOnlyComposable
    fun inlineCodeBackground(): Color = lightOnly(navy.copy(alpha = 0.07f), ElementTheme.colors.bgSubtleSecondary)

    @Composable
    @ReadOnlyComposable
    fun horizontalRule(): Color = lightOnly(navy.copy(alpha = 0.12f), ElementTheme.colors.borderInteractiveSecondary)

    @Composable
    @ReadOnlyComposable
    fun quoteText(): Color = lightOnly(Color(0xFF4A5468), ElementTheme.colors.textSecondary)

    @Composable
    @ReadOnlyComposable
    fun tableHeaderBackground(): Color = lightOnly(navy.copy(alpha = 0.035f), ElementTheme.colors.bgSubtleSecondary)

    @Composable
    @ReadOnlyComposable
    fun tableHeaderText(): Color = lightOnly(navy.copy(alpha = 0.62f), ElementTheme.colors.textSecondary)

    @Composable
    @ReadOnlyComposable
    fun tableRowSeparator(): Color = lightOnly(navy.copy(alpha = 0.07f), ElementTheme.colors.borderInteractiveSecondary)

    @Composable
    @ReadOnlyComposable
    fun quoteBar(): Color = lightOnly(navy.copy(alpha = 0.18f), ElementTheme.colors.textSecondary)

    /** The size of a heading relative to the body text, as on the web. */
    fun headingScale(level: Int): Float = when (level) {
        1 -> 1.4f
        2 -> 1.25f
        3, 4 -> 1.08f
        else -> 1f
    }

    /** Headings at the web's scale of the body text, semibold and slightly tightened. */
    @Composable
    @ReadOnlyComposable
    fun headingTextStyle(level: Int): TextStyle {
        val body = LocalTextStyle.current
        val scale = headingScale(level)
        return body.copy(
            fontSize = body.fontSize * scale,
            lineHeight = if (body.lineHeight.isSpecified) body.lineHeight * scale else body.lineHeight,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.01).em,
        )
    }

    /** The room above a heading, 0.7 times its size as on the web, on top of the spacing between blocks. */
    @Composable
    @ReadOnlyComposable
    fun headingExtraSpaceAbove(level: Int, blockSpacing: Dp): Dp {
        val body = LocalTextStyle.current
        val fontSize = if (body.fontSize.isSpecified) body.fontSize * headingScale(level) else 16.sp * headingScale(level)
        val space = with(LocalDensity.current) { (fontSize * 0.7f).toDp() }
        return (space - blockSpacing).coerceAtLeast(0.dp)
    }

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

/**
 * Leveragers: a code block on a plain card with a fine border, its language above the code, as on Element Web.
 * Long lines scroll sideways; a long press copies the code.
 */
@Composable
internal fun LeveragersCodeBlock(
    code: String,
    language: String?,
    onLongClick: () -> Unit,
    onLongClickLabel: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(LeveragersMessageStyle.codeBlockBackground())
            .border(width = 1.dp, color = LeveragersMessageStyle.codeBlockBorder(), shape = shape)
            .combinedClickable(
                interactionSource = null,
                indication = ripple(focusRingShape = shape),
                onClick = {},
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (language != null) {
            Text(
                text = language,
                style = ElementTheme.typography.fontBodyXsMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LeveragersMessageStyle.codeBlockLabel(),
            )
        }
        val codeStyle = ElementTheme.typography.fontBodySmRegular
        Text(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            text = code,
            // Airier lines, as on the web.
            style = codeStyle.copy(
                fontFamily = FontFamily.Monospace,
                lineHeight = if (codeStyle.lineHeight.isSp) (codeStyle.lineHeight.value + 4).sp else codeStyle.lineHeight,
            ),
            color = ElementTheme.colors.textPrimary,
            softWrap = false,
        )
    }
}

/** Leveragers: a separator (`<hr>`), a fine line across the message as on Element Web. */
@Composable
internal fun LeveragersHorizontalRule(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .height(1.dp)
            .background(LeveragersMessageStyle.horizontalRule())
    )
}

/** Whether the message holds a separator, at any depth. */
internal fun BlockNode.containsHorizontalRule(): Boolean = when (this) {
    is HorizontalRuleNode -> true
    is DocumentNode -> children.any { it.containsHorizontalRule() }
    is QuoteNode -> children.any { it.containsHorizontalRule() }
    is ListNode -> items.any { item -> item.children.any { it.containsHorizontalRule() } }
    is ParagraphNode, is HeaderNode, is CodeBlockNode, is TableNode -> false
}

/**
 * Leveragers: a table on a white card as on Element Web, its header greyed in small semibold letters and its rows
 * separated by a light line. Each column is as wide as its widest text up to [TableMaxTextWidth], so that long cells
 * wrap; the table scrolls sideways when wider than the bubble. [cell] draws the text of a cell (links, inline code and
 * mentions included) in the given style and colour.
 */
@Composable
internal fun LeveragersTable(
    node: TableNode,
    cell: @Composable (TableCellNode, TextStyle, Color) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bodyStyle = ElementTheme.typography.fontBodyMdRegular
    val headerStyle = ElementTheme.typography.fontBodySmMedium.copy(fontWeight = FontWeight.SemiBold)
    val columnWidths = rememberTableColumnWidths(node, bodyStyle, headerStyle)
    val tableWidth = columnWidths.fold(0.dp) { total, width -> total + width + TableCellHorizontalPadding * 2 }
    val separatorColor = LeveragersMessageStyle.tableRowSeparator()
    val shape = RoundedCornerShape(12.dp)

    @Composable
    fun TableRow(cells: ImmutableList<TableCellNode>, isHeader: Boolean) {
        Row(
            modifier = if (isHeader) Modifier.background(LeveragersMessageStyle.tableHeaderBackground()) else Modifier,
            verticalAlignment = Alignment.Top,
        ) {
            columnWidths.forEachIndexed { column, width ->
                Box(modifier = Modifier.padding(horizontal = TableCellHorizontalPadding, vertical = TableCellVerticalPadding).width(width)) {
                    cells.getOrNull(column)?.let {
                        cell(
                            it,
                            if (isHeader) headerStyle else bodyStyle,
                            if (isHeader) LeveragersMessageStyle.tableHeaderText() else ElementTheme.colors.textPrimary,
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun Separator() {
        Box(modifier = Modifier.width(tableWidth).height(1.dp).background(separatorColor))
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(LeveragersMessageStyle.codeBlockBackground())
            .border(width = 1.dp, color = LeveragersMessageStyle.codeBlockBorder(), shape = shape)
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            node.header?.let { header ->
                TableRow(cells = header, isHeader = true)
                if (node.rows.isNotEmpty()) Separator()
            }
            node.rows.forEachIndexed { index, row ->
                TableRow(cells = row, isHeader = false)
                if (index < node.rows.lastIndex) Separator()
            }
        }
    }
}

/** Each column as wide as its widest text, capped; columns after the first are at least 6 characters wide as on the web. */
@Composable
private fun rememberTableColumnWidths(node: TableNode, bodyStyle: TextStyle, headerStyle: TextStyle): List<Dp> {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(node, bodyStyle, headerStyle, density) {
        val allRows = listOfNotNull(node.header) + node.rows
        val columnCount = allRows.maxOfOrNull { it.size } ?: 0
        val minimumWidth = with(density) { (bodyStyle.fontSize * 6 * 0.6f).toDp() }
        List(columnCount) { column ->
            val widestText = allRows.withIndex().maxOfOrNull { (index, cells) ->
                val text = cells.getOrNull(column)?.text ?: return@maxOfOrNull 0
                val style = if (index == 0 && node.header != null) headerStyle else bodyStyle
                textMeasurer.measure(text, style).size.width
            } ?: 0
            // A little room for bold or code in the cell.
            val width = with(density) { (widestText * 1.06f + 2).toDp() }
            width.coerceAtLeast(if (column == 0) 0.dp else minimumWidth).coerceAtMost(TableMaxTextWidth)
        }
    }
}

private val TableMaxTextWidth = 240.dp
private val TableCellHorizontalPadding = 12.dp
private val TableCellVerticalPadding = 10.dp

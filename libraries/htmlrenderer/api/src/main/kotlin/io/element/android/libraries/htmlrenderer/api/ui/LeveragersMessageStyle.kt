/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.htmlrenderer.api.ui

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import io.element.android.compound.annotations.CoreColorToken
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.compound.tokens.generated.internal.DarkColorTokens
import io.element.android.libraries.designsystem.theme.components.Icon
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
import io.element.android.libraries.htmlrenderer.api.R
import io.element.android.libraries.htmlrenderer.api.TableCellNode
import io.element.android.libraries.htmlrenderer.api.TableNode
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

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

    /** White, as on Element Web, or gray 100 in dark mode, the value of iOS's `_bgCodeBlock` token, which Android lacks. */
    @OptIn(CoreColorToken::class)
    @Composable
    @ReadOnlyComposable
    fun codeBlockBackground(): Color = lightOnly(Color.White, DarkColorTokens.colorGray100)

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
 * Leveragers: a code block on a plain card with a fine border, as on Element Web, its lines wrapping rather than
 * scrolling sideways. Code keeps its monospaced font with its language above it; a draft (an email, a message, see
 * [CodeBlockNode.isDraft]) reads in the message's font. Every block ends with its copy button at the bottom right. The
 * rest of the block has no click of its own: a long press on it opens the message menu, as on the rest of the message.
 */
@Composable
internal fun LeveragersCodeBlock(
    code: String,
    language: String?,
    isDraft: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            // As wide as its longest line, within the bubble, so that a short block doesn't span the whole bubble.
            .width(IntrinsicSize.Max)
            .clip(shape)
            .background(LeveragersMessageStyle.codeBlockBackground())
            .border(width = 1.dp, color = LeveragersMessageStyle.codeBlockBorder(), shape = shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!isDraft && language != null) {
            Text(
                text = language,
                style = ElementTheme.typography.fontBodyXsMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LeveragersMessageStyle.codeBlockLabel(),
            )
        }
        val textStyle = if (isDraft) LocalTextStyle.current else ElementTheme.typography.fontBodySmRegular.copy(fontFamily = FontFamily.Monospace)
        // Airier lines, as on the web.
        val extraLineHeight = if (isDraft) 3 else 4
        Text(
            modifier = Modifier.fillMaxWidth(),
            text = code,
            style = textStyle.copy(
                lineHeight = if (textStyle.lineHeight.isSp) (textStyle.lineHeight.value + extraLineHeight).sp else textStyle.lineHeight,
            ),
            color = ElementTheme.colors.textPrimary,
        )
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            CodeBlockCopyButton(code = code)
        }
    }
}

/**
 * A copy icon, without a label (as in AI apps), which turns into a check for 2 seconds once tapped. It is 20 sp, so
 * that it grows with the text size set in the system settings, as on iOS. It takes no more room than the icon, so that
 * it lines up with the right edge of the text: Compose widens its touch target to the 48 dp minimum around it.
 * Screen readers still read "Copy", then "Copied".
 */
@Composable
private fun CodeBlockCopyButton(code: String) {
    val coroutineScope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val clipDataLabel = stringResource(CommonStrings.common_code_block)
    var isCopied by remember { mutableStateOf(false) }
    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2.seconds)
            isCopied = false
        }
    }
    val iconSize = with(LocalDensity.current) { 20.sp.toDp() }
    Icon(
        imageVector = if (isCopied) CompoundIcons.Check() else CompoundIcons.Copy(),
        contentDescription = stringResource(if (isCopied) R.string.leveragers_code_block_copied else CommonStrings.action_copy),
        tint = LeveragersMessageStyle.codeBlockLabel(),
        modifier = Modifier
            .size(iconSize)
            .clickable(
                interactionSource = null,
                // As wide as the touch target, since the icon itself is smaller.
                indication = ripple(bounded = false, radius = 24.dp),
                role = Role.Button,
            ) {
                coroutineScope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(clipDataLabel, code.trim('\n'))))
                }
                isCopied = true
            },
    )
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

/** Leveragers: what is drawn of a table, and what is left out of a very big one, counted below it as for a table file. */
@Composable
internal fun LeveragersTable(
    table: LeveragersShownTable,
    modifier: Modifier = Modifier,
    cell: @Composable (TableCellNode, TextStyle, Color) -> Unit,
) {
    if (table.hiddenRowCount == 0 && table.hiddenColumnCount == 0) {
        TableCard(node = table.node, modifier = modifier, cell = cell)
        return
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TableCard(node = table.node, cell = cell)
        if (table.hiddenRowCount > 0) {
            TableNote(stringResource(R.string.leveragers_table_rows_not_shown, table.hiddenRowCount))
        }
        if (table.hiddenColumnCount > 0) {
            TableNote(stringResource(R.string.leveragers_table_columns_not_shown, table.hiddenColumnCount))
        }
    }
}

@Composable
private fun TableNote(text: String) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

/**
 * Leveragers: a table on a white card as on Element Web, its header greyed in small semibold letters and its rows
 * separated by a light line, always within the bubble's width as in the iOS app: the columns share the width when
 * they're too wide, and each row becomes a card of "column: value" lines when even narrow columns don't fit (see
 * [LeveragersTableMeasurePolicy]). [cell] draws the text of a cell (links, inline code and mentions included) in the
 * given style and colour. Accessibility services read the table one row per line, as its cells aren't laid out in order.
 */
@Composable
private fun TableCard(
    node: TableNode,
    modifier: Modifier = Modifier,
    cell: @Composable (TableCellNode, TextStyle, Color) -> Unit,
) {
    val columnCount = node.columnCount()
    if (columnCount == 0) return
    val bodyStyle = ElementTheme.typography.fontBodyMdRegular
    val headerStyle = ElementTheme.typography.fontBodySmMedium.copy(fontWeight = FontWeight.SemiBold)
    val headerColor = LeveragersMessageStyle.tableHeaderText()
    val bodyColor = ElementTheme.colors.textPrimary
    val separatorColor = LeveragersMessageStyle.tableRowSeparator()
    val header = node.header
    val shape = RoundedCornerShape(12.dp)
    // About 6 characters of the body font, the narrowest column before switching to cards, as on the web.
    val minTextWidth = with(LocalDensity.current) { (bodyStyle.fontSize * 3.6f).roundToPx() }
    val measurePolicy = remember(node, columnCount, minTextWidth) {
        LeveragersTableMeasurePolicy(rowCount = node.rows.size, columnCount = columnCount, hasHeader = header != null, minTextWidth = minTextWidth)
    }
    val accessibilityText = remember(node) {
        (listOfNotNull(node.header) + node.rows).joinToString("\n") { row -> row.joinToString(", ") { it.text.text } }
    }

    @Composable
    fun Cell(cells: ImmutableList<TableCellNode>, column: Int, isHeader: Boolean) {
        Box {
            cells.getOrNull(column)?.let {
                cell(it, if (isHeader) headerStyle else bodyStyle, if (isHeader) headerColor else bodyColor)
            }
        }
    }

    Layout(
        modifier = modifier
            .clip(shape)
            .background(LeveragersMessageStyle.codeBlockBackground())
            .border(width = 1.dp, color = LeveragersMessageStyle.codeBlockBorder(), shape = shape)
            .clearAndSetSemantics { contentDescription = accessibilityText },
        measurePolicy = measurePolicy,
        content = {
            Box(modifier = Modifier.background(LeveragersMessageStyle.tableHeaderBackground()))
            repeat(node.rows.size) {
                Box(modifier = Modifier.background(separatorColor))
            }
            if (header != null) {
                repeat(columnCount) { column -> Cell(header, column, isHeader = true) }
            }
            node.rows.forEach { row ->
                repeat(columnCount) { column -> Cell(row, column, isHeader = false) }
            }
            // The column names beside each value of the cards.
            if (header != null) {
                repeat(node.rows.size) {
                    repeat(columnCount) { column -> Cell(header, column, isHeader = true) }
                }
            }
        },
    )
}

/**
 * Leveragers: lays a table out within the width it's given, never wider, as `LeveragersTableLayout` in the iOS app.
 *
 * Columns are as wide as their text up to [TABLE_MAX_TEXT_WIDTH]. When they don't fit, the narrow ones keep their width
 * and the wide ones share the rest, down to [minTextWidth] each; below that each row becomes a card of "column: value"
 * lines.
 *
 * The children, in order: the header's background, one separator per row, the header's cells (if any), the rows' cells
 * row by row, then (with a header) the column names of the cards, row by row. The children a mode doesn't use are
 * neither measured nor placed.
 */
private class LeveragersTableMeasurePolicy(
    private val rowCount: Int,
    private val columnCount: Int,
    private val hasHeader: Boolean,
    private val minTextWidth: Int,
) : MeasurePolicy {
    private val headerBackgroundIndex = 0

    private fun separatorIndex(row: Int) = 1 + row

    private fun headerCellIndex(column: Int) = 1 + rowCount + column

    private fun dataCellIndex(row: Int, column: Int) = 1 + rowCount + (if (hasHeader) columnCount else 0) + row * columnCount + column

    private fun labelIndex(row: Int, column: Int) = 1 + rowCount + columnCount + rowCount * columnCount + row * columnCount + column

    /** Where each used child goes, given a way to know a child's height at a width (measuring it, or asking it). */
    private data class Plan(val width: Int, val height: Int, val frames: Map<Int, IntRect>)

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val placeables = mutableMapOf<Int, Placeable>()
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth else null
        val plan = plan(measurables, available) { index, width ->
            measurables[index].measure(Constraints(maxWidth = width)).also { placeables[index] = it }.height
        }
        // The background and separators fill their frame.
        val decorations = listOf(headerBackgroundIndex) + (0 until rowCount).map(::separatorIndex)
        decorations.forEach { index ->
            plan.frames[index]?.let { frame ->
                placeables[index] = measurables[index].measure(Constraints.fixed(frame.width, frame.height))
            }
        }
        return layout(plan.width.coerceIn(constraints.minWidth, constraints.maxWidth), plan.height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            plan.frames.forEach { (index, frame) ->
                placeables[index]?.place(frame.left, frame.top)
            }
        }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        naturalWidths(measurables).sumOf { it + 2 * horizontalPadding() }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        minOf(maxIntrinsicWidth(measurables, height), minTextWidth + 2 * horizontalPadding())

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        plan(measurables, width.takeIf { it != Constraints.Infinity }) { index, textWidth -> measurables[index].minIntrinsicHeight(textWidth) }.height

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        minIntrinsicHeight(measurables, width)

    private fun Density.horizontalPadding() = TABLE_CELL_HORIZONTAL_PADDING.roundToPx()

    private fun Density.naturalWidths(measurables: List<IntrinsicMeasurable>): List<Int> {
        val maxTextWidth = TABLE_MAX_TEXT_WIDTH.roundToPx()
        return List(columnCount) { column ->
            val indices = (if (hasHeader) listOf(headerCellIndex(column)) else emptyList()) + (0 until rowCount).map { dataCellIndex(it, column) }
            val widest = indices.maxOfOrNull { measurables[it].maxIntrinsicWidth(Constraints.Infinity) } ?: 0
            widest.coerceAtLeast(if (column == 0) 0 else minTextWidth).coerceAtMost(maxTextWidth)
        }
    }

    private fun Density.plan(measurables: List<IntrinsicMeasurable>, width: Int?, heightOf: (index: Int, width: Int) -> Int): Plan {
        val naturalWidths = naturalWidths(measurables)
        val padding = 2 * horizontalPadding()
        val naturalTotal = naturalWidths.sumOf { it + padding }
        val available = width ?: naturalTotal
        if (naturalTotal <= available) return gridPlan(naturalWidths, heightOf)

        // Narrow columns keep their width, the wide ones share what's left equally, as long as that's enough text.
        val textWidth = available - columnCount * padding
        val sharedColumns = naturalWidths.indices.toMutableSet()
        while (sharedColumns.isNotEmpty()) {
            val fixedWidth = naturalWidths.indices.filterNot { it in sharedColumns }.sumOf { naturalWidths[it] }
            val share = (textWidth - fixedWidth) / sharedColumns.size
            val narrowColumns = sharedColumns.filter { naturalWidths[it] <= share }
            if (narrowColumns.isNotEmpty()) {
                sharedColumns.removeAll(narrowColumns.toSet())
                continue
            }
            if (share < minTextWidth) return cardsPlan(measurables, available, heightOf)
            return gridPlan(naturalWidths.mapIndexed { column, natural -> if (column in sharedColumns) share else natural }, heightOf)
        }
        return gridPlan(naturalWidths, heightOf)
    }

    private fun Density.gridPlan(textWidths: List<Int>, heightOf: (index: Int, width: Int) -> Int): Plan {
        val frames = mutableMapOf<Int, IntRect>()
        val horizontalPadding = horizontalPadding()
        val verticalPadding = TABLE_CELL_VERTICAL_PADDING.roundToPx()
        val separatorHeight = TABLE_SEPARATOR_HEIGHT.roundToPx().coerceAtLeast(1)
        val totalWidth = textWidths.sumOf { it + 2 * horizontalPadding }
        var y = 0

        fun placeRow(cellIndices: List<Int>): Int {
            val heights = cellIndices.zip(textWidths).map { (index, width) -> heightOf(index, width) }
            val textHeight = heights.maxOrNull() ?: 0
            var x = 0
            cellIndices.zip(textWidths).forEach { (index, width) ->
                frames[index] = IntRect(IntOffset(x + horizontalPadding, y + verticalPadding), IntSize(width, textHeight))
                x += width + 2 * horizontalPadding
            }
            return textHeight + 2 * verticalPadding
        }

        if (hasHeader) {
            val height = placeRow(List(columnCount) { headerCellIndex(it) })
            frames[headerBackgroundIndex] = IntRect(IntOffset.Zero, IntSize(totalWidth, height))
            y += height
        }
        repeat(rowCount) { row ->
            if (row > 0 || hasHeader) {
                frames[separatorIndex(row)] = IntRect(IntOffset(0, y), IntSize(totalWidth, separatorHeight))
                y += separatorHeight
            }
            y += placeRow(List(columnCount) { dataCellIndex(row, it) })
        }
        return Plan(totalWidth, y, frames)
    }

    private fun Density.cardsPlan(measurables: List<IntrinsicMeasurable>, width: Int, heightOf: (index: Int, width: Int) -> Int): Plan {
        val frames = mutableMapOf<Int, IntRect>()
        val horizontalPadding = horizontalPadding()
        val verticalPadding = TABLE_CELL_VERTICAL_PADDING.roundToPx()
        val separatorHeight = TABLE_SEPARATOR_HEIGHT.roundToPx().coerceAtLeast(1)
        val labelSpacing = TABLE_CARD_LABEL_SPACING.roundToPx()
        val lineSpacing = TABLE_CARD_LINE_SPACING.roundToPx()
        val contentWidth = (width - 2 * horizontalPadding).coerceAtLeast(0)
        val labelWidth = if (hasHeader) {
            val widestLabel = (0 until columnCount).maxOfOrNull { measurables[headerCellIndex(it)].maxIntrinsicWidth(Constraints.Infinity) } ?: 0
            minOf(widestLabel, (contentWidth * 0.4f).toInt())
        } else {
            0
        }
        val valueWidth = if (hasHeader) (contentWidth - labelWidth - labelSpacing).coerceAtLeast(0) else contentWidth
        var y = 0

        repeat(rowCount) { row ->
            if (row > 0) {
                frames[separatorIndex(row)] = IntRect(IntOffset(0, y), IntSize(width, separatorHeight))
                y += separatorHeight
            }
            y += verticalPadding
            repeat(columnCount) { column ->
                if (column > 0) y += lineSpacing
                val valueIndex = dataCellIndex(row, column)
                val valueHeight = heightOf(valueIndex, valueWidth)
                var lineHeight = valueHeight
                if (hasHeader) {
                    val labelIndex = labelIndex(row, column)
                    val labelHeight = heightOf(labelIndex, labelWidth)
                    lineHeight = maxOf(lineHeight, labelHeight)
                    frames[labelIndex] = IntRect(IntOffset(horizontalPadding, y), IntSize(labelWidth, labelHeight))
                }
                val valueX = horizontalPadding + if (hasHeader) labelWidth + labelSpacing else 0
                frames[valueIndex] = IntRect(IntOffset(valueX, y), IntSize(valueWidth, valueHeight))
                y += lineHeight
            }
            y += verticalPadding
        }
        return Plan(width, y, frames)
    }
}

private val TABLE_MAX_TEXT_WIDTH = 240.dp
private val TABLE_CELL_HORIZONTAL_PADDING = 12.dp
private val TABLE_CELL_VERTICAL_PADDING = 10.dp
private val TABLE_SEPARATOR_HEIGHT = 1.dp
private val TABLE_CARD_LABEL_SPACING = 12.dp
private val TABLE_CARD_LINE_SPACING = 6.dp

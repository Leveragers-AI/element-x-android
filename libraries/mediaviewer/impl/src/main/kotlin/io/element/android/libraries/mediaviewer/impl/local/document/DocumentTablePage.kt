/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.mediaviewer.impl.R
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableList

/**
 * Leveragers: a table file (CSV, TSV) on the document page, as in the iOS app: a white card headed by its first row
 * in small grey letters, rows separated by a fine line, columns as wide as their text up to [MAX_COLUMN_WIDTH] so that
 * long cells wrap, numbers aligned right on one line. The header stays at the top while scrolling; a table wider than
 * the screen scrolls sideways. Rows past [FormattedDocument.MAXIMUM_ROW_COUNT] and columns past
 * [FormattedDocument.MAXIMUM_COLUMN_COUNT] are counted below it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DocumentTablePage(
    table: FormattedDocument.Table,
    topPadding: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val bodyStyle = ElementTheme.typography.fontBodyMdRegular.copy(color = ElementTheme.colors.textPrimary)
    val headerStyle = ElementTheme.typography.fontBodySmMedium.copy(fontWeight = FontWeight.SemiBold, color = TableHeaderText)
    val columnWidths = rememberColumnWidths(table, bodyStyle, headerStyle)
    val tableWidth = columnWidths.fold(0.dp) { total, width -> total + width + CellHorizontalPadding * 2 }
    // A page can't be drawn wider than this; the column limit keeps tables well within it on today's screens.
    val maximumPageWidth = with(LocalDensity.current) { MAXIMUM_PAGE_WIDTH_IN_PIXELS.toDp() }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val pageWidth = maxOf(maxWidth, tableWidth + PageHorizontalPadding * 2).coerceAtMost(maximumPageWidth)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                // Below the viewer's top bar, so that the header sticks right under it rather than behind it.
                .padding(top = topPadding)
                .horizontalScroll(rememberScrollState())
                .width(pageWidth)
                .fillMaxHeight(),
            contentPadding = PaddingValues(
                start = PageHorizontalPadding,
                end = PageHorizontalPadding,
                top = 24.dp,
                bottom = bottomPadding + 24.dp,
            ),
            // The rows' borders overlap, as one fine line between two rows.
            verticalArrangement = Arrangement.spacedBy(-TableBorderWidth),
        ) {
            stickyHeader {
                TableRow(
                    cells = table.header,
                    columnWidths = columnWidths,
                    numericColumns = table.numericColumns,
                    style = headerStyle,
                    background = TableHeaderBackground,
                    shape = if (table.rows.isEmpty()) TableShape else TableTopShape,
                )
            }
            itemsIndexed(table.rows) { index, row ->
                TableRow(
                    cells = row,
                    columnWidths = columnWidths,
                    numericColumns = table.numericColumns,
                    style = bodyStyle,
                    background = Color.White,
                    shape = if (index == table.rows.lastIndex) TableBottomShape else RectangleShape,
                )
            }
            if (table.hiddenRowCount > 0) {
                item {
                    TableNote(stringResource(R.string.leveragers_document_rows_not_shown, table.hiddenRowCount))
                }
            }
            if (table.hiddenColumnCount > 0) {
                item {
                    TableNote(stringResource(R.string.leveragers_document_columns_not_shown, table.hiddenColumnCount))
                }
            }
        }
    }
}

/** A line below the table, saying what it leaves out. */
@Composable
private fun TableNote(text: String) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmRegular,
        color = NoteText,
        modifier = Modifier.padding(top = 12.dp + TableBorderWidth),
    )
}

@Composable
private fun TableRow(
    cells: ImmutableList<String>,
    columnWidths: ImmutableList<Dp>,
    numericColumns: ImmutableSet<Int>,
    style: TextStyle,
    background: Color,
    shape: Shape,
) {
    Row(
        modifier = Modifier
            .background(background, shape)
            .border(TableBorderWidth, TableBorder, shape),
    ) {
        columnWidths.forEachIndexed { column, width ->
            val isNumeric = column in numericColumns
            Text(
                text = cells.getOrElse(column) { "" },
                style = style,
                textAlign = if (isNumeric) TextAlign.End else TextAlign.Start,
                maxLines = if (isNumeric) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = CellHorizontalPadding, vertical = CellVerticalPadding)
                    .width(width),
            )
        }
    }
}

/**
 * Each column as wide as its widest text among the first rows, between [MIN_COLUMN_WIDTH] and [MAX_COLUMN_WIDTH]. Only
 * the start of each text is measured: more than [MEASURED_CHARACTER_COUNT] characters is wider than the column anyway.
 */
@Composable
private fun rememberColumnWidths(table: FormattedDocument.Table, bodyStyle: TextStyle, headerStyle: TextStyle): ImmutableList<Dp> {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(table, bodyStyle, headerStyle, density) {
        val sampledRows = table.rows.take(MEASURED_ROW_COUNT)
        List(table.header.size) { column ->
            val headerWidth = textMeasurer.measure(table.header[column].take(MEASURED_CHARACTER_COUNT), headerStyle).size.width
            val widest = sampledRows.maxOfOrNull { row ->
                val cell = row.getOrNull(column).orEmpty().take(MEASURED_CHARACTER_COUNT)
                if (cell.isEmpty()) 0 else textMeasurer.measure(cell, bodyStyle).size.width
            } ?: 0
            with(density) { (maxOf(headerWidth, widest) + 2).toDp() }.coerceIn(MIN_COLUMN_WIDTH, MAX_COLUMN_WIDTH)
        }.toImmutableList()
    }
}

private val Navy = Color(0xFF0F1627)
private val TableBorder = Navy.copy(alpha = 0.1f)
private val TableHeaderBackground = Navy.copy(alpha = 0.035f).compositeOver(Color.White)
private val TableHeaderText = Navy.copy(alpha = 0.62f)
private val NoteText = Navy.copy(alpha = 0.5f)
private val TableBorderWidth = 1.dp
private val TableTopShape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp)
private val TableBottomShape = RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp)
private val TableShape = RoundedCornerShape(10.dp)
private val PageHorizontalPadding = 20.dp
private val CellHorizontalPadding = 10.dp
private val CellVerticalPadding = 8.dp
private val MIN_COLUMN_WIDTH = 40.dp
private val MAX_COLUMN_WIDTH = 240.dp
private const val MEASURED_ROW_COUNT = 200
private const val MEASURED_CHARACTER_COUNT = 100
private const val MAXIMUM_PAGE_WIDTH_IN_PIXELS = 200_000

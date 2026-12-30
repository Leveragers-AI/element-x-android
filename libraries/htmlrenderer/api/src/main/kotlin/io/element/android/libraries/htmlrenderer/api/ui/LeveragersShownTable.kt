/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.htmlrenderer.api.ui

import io.element.android.libraries.htmlrenderer.api.BlockNode
import io.element.android.libraries.htmlrenderer.api.CodeBlockNode
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.HeaderNode
import io.element.android.libraries.htmlrenderer.api.HorizontalRuleNode
import io.element.android.libraries.htmlrenderer.api.ListNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import io.element.android.libraries.htmlrenderer.api.QuoteNode
import io.element.android.libraries.htmlrenderer.api.TableNode
import kotlinx.collections.immutable.toImmutableList
import java.util.IdentityHashMap

/** As many rows and columns at most as a table file (CSV, TSV) in the media viewer. */
private const val MAXIMUM_ROW_COUNT = 1000
private const val MAXIMUM_COLUMN_COUNT = 100

/**
 * Unlike the one of a table file, a whole table is drawn at once: the time it takes depends on its cells, whatever its shape, and the app is frozen
 * meanwhile. It is about 0.3 second for this many on a computer, and a phone is several times slower.
 */
private const val MAXIMUM_CELL_COUNT = 2000

/**
 * Leveragers: what is drawn of a table.
 *
 * @property node the table without the rows and columns left out.
 * @property hiddenRowCount the rows left out.
 * @property hiddenColumnCount the columns left out.
 */
internal data class LeveragersShownTable(
    val node: TableNode,
    val hiddenRowCount: Int,
    val hiddenColumnCount: Int,
)

/** What is drawn of each table of a message, or of a block of a document: they are drawn together, so they share the cells there can be. */
internal fun DocumentNode.shownTables(): Map<TableNode, LeveragersShownTable> {
    var remainingCellCount = MAXIMUM_CELL_COUNT
    val shownTables = IdentityHashMap<TableNode, LeveragersShownTable>()
    tables().forEach { table ->
        val shownTable = table.shown(remainingCellCount)
        remainingCellCount -= shownTable.node.rows.size * shownTable.node.columnCount()
        shownTables[table] = shownTable
    }
    return shownTables
}

private fun BlockNode.tables(): List<TableNode> = when (this) {
    is TableNode -> listOf(this)
    is DocumentNode -> children.flatMap { it.tables() }
    is QuoteNode -> children.flatMap { it.tables() }
    is ListNode -> items.flatMap { item -> item.children.flatMap { it.tables() } }
    is ParagraphNode, is HeaderNode, is CodeBlockNode, is HorizontalRuleNode -> emptyList()
}

internal fun TableNode.columnCount(): Int = maxOf(header?.size ?: 0, rows.maxOfOrNull { it.size } ?: 0)

private fun TableNode.shown(maximumCellCount: Int): LeveragersShownTable {
    val columnCount = columnCount()
    val shownColumnCount = columnCount.coerceAtMost(MAXIMUM_COLUMN_COUNT)
    val shownRowCount = minOf(rows.size, MAXIMUM_ROW_COUNT, maximumCellCount / shownColumnCount.coerceAtLeast(1))
    return LeveragersShownTable(
        node = TableNode(
            header = header?.take(shownColumnCount)?.toImmutableList(),
            rows = rows.take(shownRowCount).map { it.take(shownColumnCount).toImmutableList() }.toImmutableList(),
        ),
        hiddenRowCount = rows.size - shownRowCount,
        hiddenColumnCount = columnCount - shownColumnCount,
    )
}

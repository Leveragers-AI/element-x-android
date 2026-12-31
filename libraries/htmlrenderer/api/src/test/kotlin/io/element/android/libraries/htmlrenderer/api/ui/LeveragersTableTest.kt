/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.htmlrenderer.api.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.htmlrenderer.api.BlockNode
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.QuoteNode
import io.element.android.libraries.htmlrenderer.api.TableCellNode
import io.element.android.libraries.htmlrenderer.api.TableNode
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.junit.Test

class LeveragersTableTest : RobolectricTest() {
    @Test
    fun `a table is shown whole up to 2000 cells`() = runAndroidComposeUiTest<ComponentActivity> {
        setBlocks(aTable(rowCount = 400, columnCount = 5))
        assertThat(shownTableSizes()).containsExactly(400 to 5)
        onAllNodesWithText("not shown", substring = true).assertCountEquals(0)
    }

    @Test
    fun `the rows beyond 2000 cells are counted below the table`() = runAndroidComposeUiTest<ComponentActivity> {
        setBlocks(aTable(rowCount = 500, columnCount = 5))
        assertThat(shownTableSizes()).containsExactly(400 to 5)
        onNodeWithText("Rows not shown: 100.").assertExists()
        onAllNodesWithText("Columns not shown", substring = true).assertCountEquals(0)
    }

    @Test
    fun `a wide table is cut at 100 columns too`() = runAndroidComposeUiTest<ComponentActivity> {
        setBlocks(aTable(rowCount = 50, columnCount = 110))
        assertThat(shownTableSizes()).containsExactly(20 to 100)
        onNodeWithText("Rows not shown: 30.").assertExists()
        onNodeWithText("Columns not shown: 10.").assertExists()
    }

    @Test
    fun `a narrow table is cut at 1000 rows`() = runAndroidComposeUiTest<ComponentActivity> {
        setBlocks(aTable(rowCount = 1001, columnCount = 1))
        assertThat(shownTableSizes()).containsExactly(1000 to 1)
        onNodeWithText("Rows not shown: 1.").assertExists()
    }

    @Test
    fun `the tables of a message share the 2000 cells`() = runAndroidComposeUiTest<ComponentActivity> {
        setBlocks(aTable(rowCount = 300, columnCount = 5), QuoteNode(persistentListOf(aTable(rowCount = 300, columnCount = 5))))
        assertThat(shownTableSizes()).containsExactly(300 to 5, 100 to 5)
        onNodeWithText("Rows not shown: 200.").assertExists()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setBlocks(vararg blocks: BlockNode) {
        setContent {
            ElementPreview {
                HtmlMessageContent(node = DocumentNode(blocks.toList().toImmutableList()))
            }
        }
        waitForIdle()
    }

    /** The rows and columns of each table, from what the accessibility services read: a line per row, the header first. */
    private fun AndroidComposeUiTest<ComponentActivity>.shownTableSizes(): List<Pair<Int, Int>> =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes().map { node ->
            val lines = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().single().lines()
            lines.size - 1 to lines.first().split(", ").size
        }

    private fun aTable(rowCount: Int, columnCount: Int) = TableNode(
        header = List(columnCount) { aCell("Column $it") }.toImmutableList(),
        rows = List(rowCount) { row -> List(columnCount) { column -> aCell("Cell $row $column") }.toImmutableList() }.toImmutableList(),
    )

    private fun aCell(text: String) = TableCellNode(AnnotatedString(text))
}

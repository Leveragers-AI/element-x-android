/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.mediaviewer.impl.local.document.FormattedDocument.JsonTreeNode
import io.element.android.libraries.mediaviewer.impl.local.document.JsonDocument.Value
import org.junit.Test

class JsonDocumentTest {
    @Test
    fun `objects keep the order of their keys and strings their escapes`() {
        val value = JsonDocument.parse("""{"z": 1, "a": [true, null, -2.5e3], "s": "\"é😀\n"}""")
        assertThat(value).isEqualTo(
            Value.Object(
                listOf(
                    "z" to Value.Number("1"),
                    "a" to Value.Array(listOf(Value.Bool(true), Value.Null, Value.Number("-2.5e3"))),
                    "s" to Value.Str("\"é😀\n"),
                )
            )
        )
    }

    @Test
    fun `invalid JSON is rejected`() {
        listOf("", "{", "[1,]", "{\"a\" 1}", "01", "tru", "\"a", "[1] 2", "{'a': 1}", "[1, 2").forEach { text ->
            assertThat(JsonDocument.parse(text)).isNull()
            assertThat(JsonDocument.document(text)).isNull()
        }
    }

    @Test
    fun `nesting too deep is rejected rather than overflowing the stack`() {
        assertThat(JsonDocument.parse("[".repeat(10_000) + "]".repeat(10_000))).isNull()
    }

    @Test
    fun `a list of records shows as a table with a column per key`() {
        val table = JsonDocument.document("""[{"name": "A", "age": 30}, {"name": "<B>", "city": {"zip": "75"}}]""") as FormattedDocument.Table
        assertThat(table.header).containsExactly("name", "age", "city").inOrder()
        assertThat(table.rows).containsExactly(listOf("A", "30", ""), listOf("<B>", "", "{\"zip\":\"75\"}")).inOrder()
        assertThat(table.numericColumns).containsExactly(1)
    }

    @Test
    fun `any other value shows as a tree, its first levels open`() {
        val tree = JsonDocument.document("""{"a": {"b": {"c": "<x>"}}, "list": []}""") as FormattedDocument.JsonTree
        val root = tree.root
        assertThat(root.container!!.count).isEqualTo(2)
        assertThat(root.container.isInitiallyOpen).isTrue()
        val a = root.container.children[0]
        assertThat(a.label).isEqualTo(JsonTreeNode.Label.Key("a"))
        assertThat(a.container!!.isInitiallyOpen).isTrue()
        val b = a.container.children.single()
        assertThat(b.container!!.isInitiallyOpen).isFalse()
        assertThat(b.container.children.single().scalar).isEqualTo(JsonTreeNode.Scalar("\"<x>\"", JsonTreeNode.ScalarType.STRING))
        val list = root.container.children[1]
        assertThat(list.container!!.children).isEmpty()
        assertThat(list.container.isObject).isFalse()
    }

    @Test
    fun `a long list stops after its first rows, saying how many more there are`() {
        val records = (0 until FormattedDocument.MAXIMUM_ROW_COUNT + 5).joinToString(",", "[", "]") { "{\"n\": $it}" }
        val table = JsonDocument.document(records) as FormattedDocument.Table
        assertThat(table.rows).hasSize(FormattedDocument.MAXIMUM_ROW_COUNT)
        assertThat(table.hiddenRowCount).isEqualTo(5)

        val numbers = (0 until FormattedDocument.MAXIMUM_ROW_COUNT + 5).joinToString(",", "[", "]")
        val tree = JsonDocument.document(numbers) as FormattedDocument.JsonTree
        assertThat(tree.root.container!!.children).hasSize(FormattedDocument.MAXIMUM_ROW_COUNT)
        assertThat(tree.root.container.hiddenCount).isEqualTo(5)
    }

    @Test
    fun `JSON files are formatted, going by their extension`() {
        assertThat(FormattedDocument.Kind.of("data.JSON")).isEqualTo(FormattedDocument.Kind.JSON)
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import androidx.compose.runtime.Immutable
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet

/**
 * Leveragers: a file shown formatted in the media viewer rather than as raw text or as a file to open elsewhere, as in
 * the iOS app (FormattedDocumentRenderer.swift).
 */
@Immutable
sealed interface FormattedDocument {
    /** A Markdown file, drawn with the message styles. */
    data class Markdown(val node: DocumentNode) : FormattedDocument

    /**
     * A table (CSV, TSV), headed by its first row.
     *
     * @property header the cells of the first row, one per column, at most [MAXIMUM_COLUMN_COUNT].
     * @property rows the other rows, as many cells as columns, at most [MAXIMUM_ROW_COUNT].
     * @property numericColumns the columns of numbers, aligned right.
     * @property hiddenRowCount the rows left out after [MAXIMUM_ROW_COUNT].
     * @property hiddenColumnCount the columns left out after [MAXIMUM_COLUMN_COUNT].
     */
    data class Table(
        val header: ImmutableList<String>,
        val rows: ImmutableList<ImmutableList<String>>,
        val numericColumns: ImmutableSet<Int>,
        val hiddenRowCount: Int,
        val hiddenColumnCount: Int = 0,
    ) : FormattedDocument

    /** A JSON value other than a list of records, as a tree. */
    data class JsonTree(val root: JsonTreeNode) : FormattedDocument

    /**
     * A line of a JSON tree: a container (object or array) that opens on its children, or a value.
     *
     * @property id the node's place in the tree, unique in it.
     * @property depth how deep the node is, 0 for the root.
     * @property label the key or index of the node in its container, null for the root.
     * @property container the node's children when it's an object or an array.
     * @property scalar the node's value when it's neither.
     */
    @Immutable
    data class JsonTreeNode(
        val id: Int,
        val depth: Int,
        val label: Label?,
        val container: Container? = null,
        val scalar: Scalar? = null,
    ) {
        sealed interface Label {
            data class Key(val key: String) : Label
            data class Index(val index: Int) : Label
        }

        /**
         * @property isObject whether it's an object, else an array.
         * @property count how many members or elements it has.
         * @property children the ones shown, at most [MAXIMUM_ROW_COUNT].
         * @property hiddenCount the ones left out.
         * @property isInitiallyOpen whether it starts open: the first levels do.
         */
        data class Container(
            val isObject: Boolean,
            val count: Int,
            val children: ImmutableList<JsonTreeNode>,
            val hiddenCount: Int,
            val isInitiallyOpen: Boolean,
        )

        data class Scalar(val text: String, val type: ScalarType)

        enum class ScalarType { STRING, NUMBER, LITERAL }
    }

    companion object {
        /** A table shows this many rows at most, the rest are counted below it. */
        const val MAXIMUM_ROW_COUNT = 1000

        /**
         * A table shows this many columns at most, the rest are counted below it: a page can't be drawn wider than
         * about 262,000 pixels, which a few hundred columns would exceed.
         */
        const val MAXIMUM_COLUMN_COUNT = 100

        /** A text of the page (a cell…) shows this many characters at most, so that a huge one doesn't freeze the page. */
        const val MAXIMUM_TEXT_LENGTH = 1000

        /** The given text cut at [MAXIMUM_TEXT_LENGTH] characters, with an ellipsis when it's cut. */
        fun shortened(text: String): String {
            if (text.length <= MAXIMUM_TEXT_LENGTH) return text
            // Not between the two halves of a character outside the basic plane (an emoji…).
            val length = if (text[MAXIMUM_TEXT_LENGTH - 1].isHighSurrogate()) MAXIMUM_TEXT_LENGTH - 1 else MAXIMUM_TEXT_LENGTH
            return text.take(length) + "…"
        }
    }

    /** The formats shown formatted, going by the file's extension. */
    enum class Kind(val extensions: Set<String>) {
        MARKDOWN(setOf("md", "markdown", "mdown", "mkd", "mkdn")),
        JSON(setOf("json")),
        CSV(setOf("csv")),
        TSV(setOf("tsv", "tab"));

        companion object {
            fun of(filename: String): Kind? {
                val extension = filename.substringAfterLast('.', missingDelimiterValue = "").lowercase()
                return entries.firstOrNull { extension in it.extensions }
            }
        }
    }
}

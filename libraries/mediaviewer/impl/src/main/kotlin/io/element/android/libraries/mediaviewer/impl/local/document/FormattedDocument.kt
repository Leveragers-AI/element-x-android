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

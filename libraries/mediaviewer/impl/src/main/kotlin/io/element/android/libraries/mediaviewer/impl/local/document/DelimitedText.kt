/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet

/**
 * Leveragers: reads CSV or TSV as a table headed by the first row, as in the iOS app
 * (DelimitedTextDocumentRenderer.swift).
 */
object DelimitedText {
    /**
     * The separator of a CSV file: a semicolon when the header row has more of them than commas, as spreadsheets write
     * in languages whose decimal separator is a comma.
     */
    fun likelySeparator(text: String): Char {
        val header = rows(text.take(4096), separator = ',').firstOrNull()?.joinToString(",").orEmpty()
        return if (header.count { it == ';' } > header.count { it == ',' }) ';' else ','
    }

    /**
     * The table of the given text, cut at [FormattedDocument.MAXIMUM_ROW_COUNT] rows and
     * [FormattedDocument.MAXIMUM_COLUMN_COUNT] columns, its cells at [FormattedDocument.MAXIMUM_TEXT_LENGTH] characters;
     * null when it has no rows.
     */
    fun table(text: String, separator: Char): FormattedDocument.Table? {
        val rows = rows(text, separator)
        val header = rows.firstOrNull() ?: return null
        val bodyRows = rows.drop(1).take(FormattedDocument.MAXIMUM_ROW_COUNT)
        val allColumnCount = (listOf(header) + bodyRows).maxOf { it.size }
        val columnCount = minOf(allColumnCount, FormattedDocument.MAXIMUM_COLUMN_COUNT)
        fun cells(row: List<String>) = List(columnCount) { FormattedDocument.shortened(row.getOrElse(it) { "" }) }.toImmutableList()
        val shownRows = bodyRows.map(::cells)
        val numericColumns = (0 until columnCount).filter { column -> isNumeric(shownRows.map { it[column] }) }
        return FormattedDocument.Table(
            header = cells(header),
            rows = shownRows.toImmutableList(),
            numericColumns = numericColumns.toImmutableSet(),
            hiddenRowCount = rows.size - 1 - bodyRows.size,
            hiddenColumnCount = allColumnCount - columnCount,
        )
    }

    /**
     * The rows of the given text (RFC 4180): fields in double quotes may hold separators, line breaks and doubled
     * quotes. Empty lines are skipped. A quote opens a quoted field only at the start of the field, elsewhere it's
     * text (`12" screen`); in TSV, which has no quoting, it's always text.
     */
    fun rows(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        val hasQuoting = separator != '\t'
        var isQuoted = false
        var isAfterClosingQuote = false
        var isFieldStart = true

        fun endRow() {
            row.add(field.toString())
            if (row != listOf("")) rows.add(row)
            row = mutableListOf()
            field.clear()
        }

        var index = 0
        while (index < text.length) {
            val character = text[index]
            index++
            if (isQuoted) {
                if (character == '"') {
                    isQuoted = false
                    isAfterClosingQuote = true
                } else {
                    field.append(character)
                }
                continue
            }
            when (character) {
                '"' -> when {
                    // A quote right after a closing one is a doubled quote, standing for one.
                    isAfterClosingQuote -> {
                        field.append('"')
                        isQuoted = true
                    }
                    hasQuoting && isFieldStart -> isQuoted = true
                    else -> field.append('"')
                }
                separator -> {
                    row.add(field.toString())
                    field.clear()
                }
                '\r' -> {
                    if (text.getOrNull(index) == '\n') index++
                    endRow()
                }
                '\n' -> endRow()
                else -> field.append(character)
            }
            isAfterClosingQuote = false
            isFieldStart = character == separator || character == '\r' || character == '\n'
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    private val numberPattern = Regex("[-+]?[0-9][0-9 .,  ]*\\s?[%€$£]?")

    /** Whether the cells hold numbers (amounts, percentages…), empty ones aside, with at least one. */
    internal fun isNumeric(cells: List<String>): Boolean {
        val values = cells.map { it.trim() }.filter { it.isNotEmpty() }
        return values.isNotEmpty() && values.all { numberPattern.matches(it) }
    }
}

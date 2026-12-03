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

    /** The table of the given text, its body cut at [FormattedDocument.MAXIMUM_ROW_COUNT] rows; null when it has no rows. */
    fun table(text: String, separator: Char): FormattedDocument.Table? {
        val rows = rows(text, separator)
        val header = rows.firstOrNull() ?: return null
        val bodyRows = rows.drop(1).take(FormattedDocument.MAXIMUM_ROW_COUNT)
        val columnCount = (listOf(header) + bodyRows).maxOf { it.size }
        val numericColumns = (0 until columnCount).filter { column -> isNumeric(bodyRows.map { it.getOrElse(column) { "" } }) }
        return FormattedDocument.Table(
            header = List(columnCount) { header.getOrElse(it) { "" } }.toImmutableList(),
            rows = bodyRows.map { row -> List(columnCount) { row.getOrElse(it) { "" } }.toImmutableList() }.toImmutableList(),
            numericColumns = numericColumns.toImmutableSet(),
            hiddenRowCount = rows.size - 1 - bodyRows.size,
        )
    }

    /**
     * The rows of the given text (RFC 4180): fields in double quotes may hold separators, line breaks and doubled
     * quotes. Empty lines are skipped.
     */
    fun rows(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var isQuoted = false
        var isAfterClosingQuote = false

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
                // A quote right after a closing one is a doubled quote, standing for one.
                '"' -> {
                    if (isAfterClosingQuote) field.append('"')
                    isQuoted = true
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

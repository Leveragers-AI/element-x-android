/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DelimitedTextTest {
    @Test
    fun `quoted fields keep their separators, line breaks and doubled quotes, empty lines are skipped`() {
        val rows = DelimitedText.rows("a,b\r\n\"x, y\",\"say \"\"hi\"\"\nthere\"\n\nlast,", separator = ',')
        assertThat(rows).isEqualTo(listOf(listOf("a", "b"), listOf("x, y", "say \"hi\"\nthere"), listOf("last", "")))
    }

    @Test
    fun `a CSV file uses semicolons when its header has more of them than commas`() {
        assertThat(DelimitedText.likelySeparator("name;amount;note\nA;1,5;x")).isEqualTo(';')
        assertThat(DelimitedText.likelySeparator("name,amount\nA,1")).isEqualTo(',')
    }

    @Test
    fun `the first row heads the table, columns of numbers align right and short rows are padded`() {
        val table = DelimitedText.table("name;amount;rate\n<A>;1 200,50;12 %\nB;-3", separator = ';')!!
        assertThat(table.header).containsExactly("name", "amount", "rate").inOrder()
        assertThat(table.rows).containsExactly(listOf("<A>", "1 200,50", "12 %"), listOf("B", "-3", "")).inOrder()
        assertThat(table.numericColumns).containsExactly(1, 2)
        assertThat(table.hiddenRowCount).isEqualTo(0)
    }

    @Test
    fun `a table shows its first rows and counts the others`() {
        val text = "n\n" + (1..FormattedDocument.MAXIMUM_ROW_COUNT + 5).joinToString("\n")
        val table = DelimitedText.table(text, separator = ',')!!
        assertThat(table.rows).hasSize(FormattedDocument.MAXIMUM_ROW_COUNT)
        assertThat(table.hiddenRowCount).isEqualTo(5)
    }

    @Test
    fun `an empty file has no table`() {
        assertThat(DelimitedText.table("\n\n", separator = ',')).isNull()
    }

    @Test
    fun `CSV and TSV files are formatted, going by their extension`() {
        assertThat(FormattedDocument.Kind.of("table.csv")).isEqualTo(FormattedDocument.Kind.CSV)
        assertThat(FormattedDocument.Kind.of("table.TSV")).isEqualTo(FormattedDocument.Kind.TSV)
        assertThat(FormattedDocument.Kind.of("table.tab")).isEqualTo(FormattedDocument.Kind.TSV)
        assertThat(FormattedDocument.Kind.of("page.html")).isNull()
    }

    @Test
    fun `a byte order mark at the start of the file is ignored`() {
        val text = FormattedDocumentParser.readText("﻿a,b\nx,y".byteInputStream())!!
        assertThat(DelimitedText.table(text, separator = ',')!!.header).containsExactly("a", "b").inOrder()
    }
}

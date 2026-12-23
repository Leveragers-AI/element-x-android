/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import androidx.compose.ui.text.AnnotatedString
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import io.element.android.libraries.htmlrenderer.test.FakeHtmlMessageParser
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

class FormattedDocumentParserTest {
    @Test
    fun `a Markdown file is a formatted document of its HTML`() {
        var parsedHtml: String? = null
        val node = DocumentNode(persistentListOf(ParagraphNode(AnnotatedString("Hello"))))
        val parser = FormattedDocumentParser(
            htmlMessageParser = FakeHtmlMessageParser(
                parseResult = { document ->
                    parsedHtml = document.body().html()
                    node
                },
            ),
            permalinkParser = FakePermalinkParser(),
        )
        val document = parser.parse(FormattedDocument.Kind.MARKDOWN, "# Notes\n\n**Hello**".byteInputStream())
        assertThat(document).isEqualTo(FormattedDocument.Markdown(node))
        assertThat(parsedHtml).isEqualTo("<h1>Notes</h1>\n<p><strong>Hello</strong></p>")
    }

    @Test
    fun `a file too large or not UTF-8 is shown as Element does`() {
        assertThat(FormattedDocumentParser.readText(ByteArray(FormattedDocumentParser.MAXIMUM_FILE_SIZE + 1).inputStream())).isNull()
        assertThat(FormattedDocumentParser.readText(byteArrayOf(0xC3.toByte(), 0x28).inputStream())).isNull()
        assertThat(FormattedDocumentParser.readText("\uFEFFNotes é".byteInputStream())).isEqualTo("Notes é")
    }

    @Test
    fun `only Markdown files are formatted, going by their extension`() {
        assertThat(FormattedDocument.Kind.of("Notes.MD")).isEqualTo(FormattedDocument.Kind.MARKDOWN)
        assertThat(FormattedDocument.Kind.of("notes.markdown")).isEqualTo(FormattedDocument.Kind.MARKDOWN)
        assertThat(FormattedDocument.Kind.of("notes.txt")).isNull()
        assertThat(FormattedDocument.Kind.of("README")).isNull()
    }
}

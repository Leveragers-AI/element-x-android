/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import dev.zacsweers.metro.Inject
import io.element.android.libraries.htmlrenderer.api.HtmlMessageParser
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.timeline.item.event.FormattedBody
import io.element.android.libraries.matrix.api.timeline.item.event.MessageFormat
import io.element.android.libraries.matrix.ui.messages.toHtmlDocument
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * Leveragers: reads a file shown formatted in the media viewer (see [FormattedDocument]).
 */
@Inject
class FormattedDocumentParser(
    private val htmlMessageParser: HtmlMessageParser,
    private val permalinkParser: PermalinkParser,
) {
    /**
     * The formatted document of the given file content, or null to show the file as Element does: too large to parse
     * without keeping the viewer waiting, not UTF-8 text, or nothing to show.
     */
    fun parse(kind: FormattedDocument.Kind, input: InputStream): FormattedDocument? {
        val text = readText(input) ?: return null
        return when (kind) {
            FormattedDocument.Kind.MARKDOWN -> parseMarkdown(text)
            FormattedDocument.Kind.JSON -> JsonDocument.document(text)
            FormattedDocument.Kind.CSV -> DelimitedText.table(text, DelimitedText.likelySeparator(text))
            FormattedDocument.Kind.TSV -> DelimitedText.table(text, '\t')
        }
    }

    internal fun parseMarkdown(markdown: String): FormattedDocument.Markdown? {
        // MarkdownToHtml caps the nesting; a stack overflow left despite it shows the file as Element does rather than
        // crash the app, as the callers only catch exceptions.
        val node = try {
            val document = FormattedBody(format = MessageFormat.HTML, body = MarkdownToHtml.html(markdown))
                .toHtmlDocument(permalinkParser = permalinkParser)
                ?: return null
            htmlMessageParser.parse(document)
        } catch (_: StackOverflowError) {
            return null
        }
        return node.takeIf { it.children.isNotEmpty() }?.let { FormattedDocument.Markdown(it) }
    }

    companion object {
        /** Larger files are shown as Element does, as a parse that long would keep the viewer waiting. */
        const val MAXIMUM_FILE_SIZE = 2_000_000
        private const val BUFFER_SIZE = 64 * 1024
        private const val BYTE_ORDER_MARK = "\uFEFF"

        /** The text of the file, or null when it's larger than [MAXIMUM_FILE_SIZE] or isn't UTF-8. */
        internal fun readText(input: InputStream): String? {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                if (output.size() > MAXIMUM_FILE_SIZE) return null
            }
            val bytes = output.toByteArray()
            return try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
                    .removePrefix(BYTE_ORDER_MARK)
            } catch (_: CharacterCodingException) {
                null
            }
        }
    }
}

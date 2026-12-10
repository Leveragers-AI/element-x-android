/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.copy

import io.element.android.libraries.htmlrenderer.api.CodeBlocks
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI
import java.net.URISyntaxException

/**
 * Leveragers: what "Copy text" in a message's menu puts on the clipboard, the message as the user reads it, as on
 * Element Web (`messageCopy.ts`, PR web #24) and in the iOS app (PR iOS #26).
 *
 * Two versions, and each app takes the one it reads:
 * - [text], plain text (WhatsApp, text fields): paragraphs apart, list markers written out, the lines of a block, links
 *   followed by their address, never any Markdown;
 * - [html], clean HTML (Gmail, notes, documents): bold, italics, links, lists, paragraphs and tables, with no font or
 *   colour of the app; a draft written in a block becomes ordinary paragraphs, a real code block stays a bare `<pre>`.
 */
data class MessageCopy(
    val text: String,
    val html: String,
) {
    companion object {
        /** The copy of a message: from its HTML when it has some, otherwise its text as it is. */
        fun of(body: String, html: String?): MessageCopy {
            return of(body, html?.let { Jsoup.parseBodyFragment(it).body() })
        }

        /** The copy of a message whose HTML is already parsed, [root] being its `<body>`. */
        fun of(body: String, root: Element?): MessageCopy {
            if (root == null) {
                return MessageCopy(text = body, html = linesParagraph(escaped(body).replace("\n", BR)))
            }
            val writer = PlainTextWriter()
            writeText(root, writer, keepsLines = false, depth = 0)
            return MessageCopy(text = writer.text, html = writeHtml(root, HtmlMode.NORMAL))
        }

        // Plain text

        private val PARAGRAPH_TAGS = setOf("p", "blockquote", "table", "hr", "h1", "h2", "h3", "h4", "h5", "h6", "details")

        /** The quote of the replied-to message, which older clients put in replies, and what is never shown. */
        private val SKIPPED_TAGS = setOf("mx-reply", "style", "script")

        private const val NESTED_LIST_INDENT = "   "

        @Suppress("CyclomaticComplexMethod")
        private fun writeText(node: Node, writer: PlainTextWriter, keepsLines: Boolean, depth: Int) {
            if (node is TextNode) {
                writer.write(node.wholeText, raw = keepsLines)
                return
            }
            if (node !is Element) return
            val tag = node.normalName()
            if (tag in SKIPPED_TAGS) return

            val parentKeepsLines = keepsLines
            val parentDepth = depth
            fun writeChildren(childKeepsLines: Boolean = parentKeepsLines, childDepth: Int = parentDepth) {
                node.childNodes().forEach { writeText(it, writer, childKeepsLines, childDepth) }
            }

            when {
                keepsLines && tag != "br" && tag != "img" -> {
                    // Inside a block, the lines are already in the text.
                    writeChildren()
                }
                tag == "br" -> writer.write("\n", raw = true)
                tag == "img" -> writer.write(node.attr("alt"), raw = false)
                tag == "pre" -> {
                    writer.breakLines(2)
                    writeChildren(childKeepsLines = true)
                    writer.breakLines(2)
                }
                tag == "ol" || tag == "ul" -> {
                    val lineBreaks = if (depth == 0) 2 else 1
                    writer.breakLines(lineBreaks, evenAfterListMarker = true)
                    writeChildren(childDepth = depth + 1)
                    writer.breakLines(lineBreaks)
                }
                tag == "li" -> {
                    writer.breakLines(1)
                    writer.writeListMarker(NESTED_LIST_INDENT.repeat(maxOf(depth - 1, 0)) + listMarker(node))
                    writeChildren()
                    writer.breakLines(1, evenAfterListMarker = true)
                }
                tag == "tr" -> {
                    writer.breakLines(1)
                    var isFirstCell = true
                    node.childNodes().forEach { cell ->
                        // The line breaks between the cells of the HTML (`marked` writes one per cell) are not text.
                        if (cell is TextNode && cell.isBlank) return@forEach
                        if (cell is Element && cell.normalName() in setOf("td", "th")) {
                            if (!isFirstCell) writer.write(" | ", raw = true)
                            isFirstCell = false
                        }
                        writeText(cell, writer, keepsLines, depth)
                    }
                    writer.breakLines(1)
                }
                tag == "a" -> {
                    writeChildren()
                    writer.write(linkSuffix(node), raw = true)
                }
                tag in PARAGRAPH_TAGS -> {
                    writer.breakLines(2)
                    writeChildren()
                    writer.breakLines(2)
                }
                tag == "div" || tag == "summary" -> {
                    writer.breakLines(1)
                    writeChildren()
                    writer.breakLines(1)
                }
                else -> writeChildren()
            }
        }

        private fun listMarker(item: Element): String {
            val list = item.parent()?.takeIf { it.normalName() == "ol" } ?: return "- "
            val index = list.children().filter { it.normalName() == "li" }.indexOfFirst { it === item }.coerceAtLeast(0)
            return "${listStart(list) + index}. "
        }

        private fun listStart(list: Element): Int = list.attr("start").toIntOrNull() ?: 1

        /** The address after a link whose text isn't already that address. */
        private fun linkSuffix(link: Element): String {
            val href = safeLink(link) ?: return ""
            val text = link.text().trim()
            val address = href.replace(MAILTO_PREFIX, "")
            val isAddressShown = text.isEmpty() || text == address || address.contains(text) || text.contains(address)
            return if (isAddressShown) "" else " ($address)"
        }

        /** The address of a web or email link, null for a mention or any other kind of link. */
        private fun safeLink(link: Element): String? {
            val href = link.attr("href")
            return href.takeIf { SAFE_LINK.matches(it) && !isMention(it) }
        }

        /** A link to a user, a room or a message (`https://matrix.to/#/@alice:example.org`), shown as a pill in the app. */
        private fun isMention(href: String): Boolean {
            val uri = try {
                URI(href)
            } catch (_: URISyntaxException) {
                return false
            }
            val fragment = uri.fragment ?: return false
            return uri.host == "matrix.to" || listOf("/@", "/#", "/!").any { fragment.startsWith(it) }
        }

        private val SAFE_LINK = Regex("(?i)(https?:|mailto:).*")
        private val MAILTO_PREFIX = Regex("^(?i)mailto:")

        // HTML

        private enum class HtmlMode {
            NORMAL,

            /** The line breaks of the text are kept (a draft block). */
            LINES,

            /** Inside a `<pre>`. */
            CODE,
        }

        private const val BR = "<br>"

        private val FORMATTING_TAGS = mapOf(
            "strong" to "strong",
            "b" to "strong",
            "em" to "em",
            "i" to "em",
            "u" to "u",
            "s" to "s",
            "del" to "s",
            "strike" to "s",
            "sub" to "sub",
            "sup" to "sup",
        )
        private val STRUCTURE_TAGS = setOf("p", "blockquote", "ul", "li", "thead", "tbody", "tr", "th", "td")
        private val HEADING = Regex("h[1-6]")

        @Suppress("CyclomaticComplexMethod")
        private fun writeHtml(node: Node, mode: HtmlMode): String {
            if (node is TextNode) {
                val text = escaped(node.wholeText)
                return if (mode == HtmlMode.LINES) text.replace("\n", BR) else text
            }
            if (node !is Element) return ""
            val tag = node.normalName()
            if (tag in SKIPPED_TAGS) return ""

            fun children(childMode: HtmlMode = mode) = node.childNodes().joinToString("") { writeHtml(it, childMode) }

            val formattingTag = FORMATTING_TAGS[tag]
            return when {
                tag == "br" -> BR
                tag == "img" -> escaped(node.attr("alt"))
                mode != HtmlMode.NORMAL -> children()
                tag == "pre" -> if (isDraft(node)) {
                    linesParagraph(children(HtmlMode.LINES))
                } else {
                    "<pre>${children(HtmlMode.CODE).removeSuffix("\n")}</pre>"
                }
                formattingTag != null -> "<$formattingTag>${children()}</$formattingTag>"
                HEADING.matches(tag) -> "<p><strong>${children()}</strong></p>"
                tag == "a" -> safeLink(node)?.let { "<a href=\"${escaped(it)}\">${children()}</a>" } ?: children()
                tag == "ol" -> {
                    val start = listStart(node)
                    val startAttribute = if (start > 1) " start=\"$start\"" else ""
                    "<ol$startAttribute>${children()}</ol>"
                }
                tag == "table" -> "<table border=\"1\" cellpadding=\"6\" cellspacing=\"0\">${children()}</table>"
                tag == "hr" -> "<hr>"
                tag in STRUCTURE_TAGS -> "<$tag>${children()}</$tag>"
                else -> children()
            }
        }

        /** A block the agent used for a draft (an email, a message to send) rather than for code, as the timeline shows it. */
        private fun isDraft(pre: Element): Boolean {
            return CodeBlocks.isDraft(CodeBlocks.languageClass(pre), pre.wholeText().trimEnd('\n'))
        }

        private val LINE_BREAKS_AT_ENDS = Regex("^($BR)+|($BR)+$")

        /** Text whose line breaks are `<br>`, as a paragraph, without the breaks at its ends. */
        private fun linesParagraph(html: String): String = "<p>${html.replace(LINE_BREAKS_AT_ENDS, "")}</p>"

        private fun escaped(text: String): String {
            return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
        }
    }
}

/** Plain text written piece by piece, with the white space collapsed as the app shows it. */
private class PlainTextWriter {
    private val output = StringBuilder()

    /** Whether nothing was written since the last list marker, so that the first block of the item stays on its line. */
    private var isAfterListMarker = false

    val text: String
        get() = output.toString()
            .replace(SPACES_BEFORE_LINE_BREAK, "\n")
            .replace(BLANK_LINES, "\n\n")
            .trim()

    /** Writes [string], as it is when [raw], otherwise with its white space collapsed into single spaces. */
    fun write(string: String, raw: Boolean) {
        var value = string
        if (!raw) {
            value = value.replace(WHITE_SPACE, " ")
            if (output.isEmpty() || output.endsWith("\n")) {
                value = value.removePrefix(" ")
            }
            if (value.isEmpty() || value == " " && output.endsWith(" ")) return
        }
        if (value.isEmpty()) return
        output.append(value)
        isAfterListMarker = false
    }

    /** Writes the marker of a list item ("1. ", "- "), as it is. */
    fun writeListMarker(marker: String) {
        output.append(marker)
        isAfterListMarker = true
    }

    /**
     * Ends the current line, leaving [count] line breaks (1: the next line, 2: a blank line), never at the start.
     *
     * Nothing right after a list marker, unless [evenAfterListMarker] (a list in a list, an empty item): the paragraph of an item
     * (`<li><p>`, what Markdown gives for items apart from each other) starts on the marker's line, as the app shows it.
     */
    fun breakLines(count: Int, evenAfterListMarker: Boolean = false) {
        if (isAfterListMarker && !evenAfterListMarker) return
        isAfterListMarker = false
        while (output.isNotEmpty() && (output.last() == ' ' || output.last() == '\t')) {
            output.setLength(output.length - 1)
        }
        if (output.isEmpty()) return
        val current = output.takeLastWhile { it == '\n' }.length
        repeat(count - current) { output.append('\n') }
    }

    private companion object {
        val SPACES_BEFORE_LINE_BREAK = Regex("[ \t]+\n")
        val BLANK_LINES = Regex("\n{3,}")
        val WHITE_SPACE = Regex("\\s+")
    }
}

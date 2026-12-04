/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.Image
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.Text
import org.commonmark.parser.Parser
import org.commonmark.renderer.NodeRenderer
import org.commonmark.renderer.html.HtmlNodeRendererContext
import org.commonmark.renderer.html.HtmlRenderer

/**
 * Leveragers: turns a Markdown file into HTML for the message renderer, as in the iOS app (MarkdownDocumentRenderer.swift).
 *
 * The HTML loads nothing and runs nothing: HTML written in the Markdown shows as text, images become links to them,
 * and only links to the web or to an email address are kept.
 */
object MarkdownToHtml {
    private val extensions = listOf(TablesExtension.create(), StrikethroughExtension.create())

    /**
     * How deeply blocks (quotes, lists) and inline styles may nest. Deeper ones show as text: the renderers that follow,
     * commonmark's, the message parser and the message view, all recurse once per level, and a few KB of `>` would
     * otherwise overflow the stack and crash the app.
     */
    internal const val MAXIMUM_NESTING = 16

    private val parser = Parser.builder()
        .extensions(extensions)
        .maxOpenBlockParsers(MAXIMUM_NESTING)
        .maxInlineNesting(MAXIMUM_NESTING)
        .build()
    private val renderer = HtmlRenderer.builder()
        .extensions(extensions)
        .escapeHtml(true)
        .softbreak(" ")
        .nodeRendererFactory { context -> SafeLinkRenderer(context) }
        .build()

    fun html(markdown: String): String = renderer.render(parser.parse(markdown))

    /** Whether a link leads to the web or to an email address, the only ones kept. */
    internal fun isSafeDestination(destination: String): Boolean {
        val scheme = destination.substringBefore(':', missingDelimiterValue = "").lowercase()
        return scheme in SAFE_SCHEMES
    }

    private val SAFE_SCHEMES = setOf("http", "https", "mailto")

    /** Writes links and images: a link only to a safe destination, an image as a link to it with its description. */
    private class SafeLinkRenderer(private val context: HtmlNodeRendererContext) : NodeRenderer {
        private val writer = context.writer

        override fun getNodeTypes(): Set<Class<out Node>> = setOf(Link::class.java, Image::class.java)

        override fun render(node: Node) {
            val destination = when (node) {
                is Link -> node.destination
                is Image -> node.destination
                else -> null
            }?.takeIf(::isSafeDestination)
            if (destination != null) {
                writer.tag("a", mapOf("href" to context.encodeUrl(destination)))
            }
            if (node is Image && node.firstChild == null) {
                // An image without a description shows its address.
                writer.text(destination.orEmpty())
            } else {
                renderChildren(node)
            }
            if (destination != null) {
                writer.tag("/a")
            }
        }

        private fun renderChildren(parent: Node) {
            var child = parent.firstChild
            while (child != null) {
                val next = child.next
                // The text of an image's description is written as text, whatever it holds.
                if (parent is Image && child is Text) writer.text(child.literal) else context.render(child)
                child = next
            }
        }
    }
}

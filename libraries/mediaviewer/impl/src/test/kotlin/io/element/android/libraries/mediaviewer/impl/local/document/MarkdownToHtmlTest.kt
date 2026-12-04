/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MarkdownToHtmlTest {
    private fun html(markdown: String) = MarkdownToHtml.html(markdown).replace("\n", "")

    @Test
    fun `headings, emphasis, lists, quotes and separators become their HTML elements`() {
        val html = html(
            """
            # Title

            Some **bold**, *italic*, ~~struck~~ and `code`.

            3. Three
            4. Four

            - One
              - Nested

            > Quoted

            ---
            """.trimIndent()
        )
        assertThat(html).isEqualTo(
            "<h1>Title</h1>" +
                "<p>Some <strong>bold</strong>, <em>italic</em>, <del>struck</del> and <code>code</code>.</p>" +
                "<ol start=\"3\"><li>Three</li><li>Four</li></ol>" +
                "<ul><li>One<ul><li>Nested</li></ul></li></ul>" +
                "<blockquote><p>Quoted</p></blockquote>" +
                "<hr />"
        )
    }

    @Test
    fun `a table has header cells`() {
        val html = html(
            """
            | Name | Total |
            |---|---:|
            | A | 10 € |
            """.trimIndent()
        )
        assertThat(html).contains("<thead><tr><th>Name</th><th align=\"right\">Total</th></tr></thead>")
        assertThat(html).contains("<tbody><tr><td>A</td><td align=\"right\">10 €</td></tr></tbody>")
    }

    @Test
    fun `a code block keeps its lines and its language`() {
        val html = MarkdownToHtml.html("```json\n{\"a\": 1}\n{\"b\": 2}\n```")
        assertThat(html).isEqualTo("<pre><code class=\"language-json\">{&quot;a&quot;: 1}\n{&quot;b&quot;: 2}\n</code></pre>\n")
    }

    @Test
    fun `HTML written in the Markdown shows as text and never runs`() {
        val html = html("Hello <img src=x onerror=alert(1)> <b>world</b>")
        assertThat(html).doesNotContain("<img")
        assertThat(html).doesNotContain("<b>")
        assertThat(html).contains("&lt;img src=x onerror=alert(1)&gt;")
    }

    @Test
    fun `web links are kept but other schemes lose their link`() {
        val html = html("[web](https://example.com) [mail](mailto:a@example.com) [script](javascript:alert(1))")
        assertThat(html).isEqualTo("<p><a href=\"https://example.com\">web</a> <a href=\"mailto:a@example.com\">mail</a> script</p>")
    }

    @Test
    fun `an image isn't loaded, its description links to it instead`() {
        assertThat(html("![A chart](https://example.com/chart.png)"))
            .isEqualTo("<p><a href=\"https://example.com/chart.png\">A chart</a></p>")
        assertThat(html("![](https://example.com/chart.png)"))
            .isEqualTo("<p><a href=\"https://example.com/chart.png\">https://example.com/chart.png</a></p>")
    }

    @Test
    fun `nesting past the limit shows as text instead of overflowing the stack`() {
        val quotes = MarkdownToHtml.html(">".repeat(20_000) + " deep")
        assertThat(quotes.split("<blockquote>").size - 1).isIn(1..MarkdownToHtml.MAXIMUM_NESTING)
        assertThat(quotes).contains("deep")

        val lists = MarkdownToHtml.html((0 until 2_000).joinToString("\n") { "  ".repeat(it) + "- item" })
        assertThat(lists.split("<li>").size - 1).isAtMost(MarkdownToHtml.MAXIMUM_NESTING)

        val emphasis = MarkdownToHtml.html("*".repeat(20_000) + "x" + "*".repeat(20_000))
        assertThat(emphasis.split("<em>").size + emphasis.split("<strong>").size - 2).isAtMost(MarkdownToHtml.MAXIMUM_NESTING)

        val images = MarkdownToHtml.html("![".repeat(5_000) + "x" + "](https://example.com)".repeat(5_000))
        assertThat(images.split("<a ").size - 1).isAtMost(MarkdownToHtml.MAXIMUM_NESTING)
    }
}

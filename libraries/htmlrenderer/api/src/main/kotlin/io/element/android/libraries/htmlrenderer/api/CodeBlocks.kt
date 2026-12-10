/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.htmlrenderer.api

import org.jsoup.nodes.Element

/**
 * Leveragers: what a code block (`<pre>`) holds, shared by the timeline (draft or code) and Copy in a message's menu.
 */
object CodeBlocks {
    /** The language of a code block, from the `language-…` class of its `<code>`, in lower case. */
    fun languageClass(pre: Element): String? {
        val code = pre.children().firstOrNull { it.tagName() == "code" } ?: return null
        return code.classNames()
            .firstNotNullOfOrNull { className -> className.removePrefix(LANGUAGE_CLASS_PREFIX).takeIf { it != className } }
            ?.lowercase()
    }

    /**
     * Whether a code block holds prose rather than code, as in the iOS app: a plain text language, or no language and
     * text that reads like prose (an email, a message), without code's symbols or indented lines.
     */
    fun isDraft(languageClass: String?, code: String): Boolean {
        if (languageClass != null) return languageClass in PROSE_LANGUAGES
        if (code.lines().any { it.startsWith("  ") || it.startsWith("\t") }) return false
        val characters = code.filterNot { it.isWhitespace() }
        if (characters.isEmpty()) return false
        val symbols = characters.count { it in CODE_SYMBOLS }
        return symbols.toDouble() / characters.length < DRAFT_MAX_SYMBOL_RATIO
    }

    private const val LANGUAGE_CLASS_PREFIX = "language-"

    /** The languages of code blocks holding prose, shown as drafts. */
    private val PROSE_LANGUAGES = setOf("text", "txt", "plain", "plaintext", "markdown", "md", "email", "mail")

    /** The characters of code; a block without language is a draft when they are under 2 % of its text. */
    private const val CODE_SYMBOLS = "{}[]()<>=;$|\\/_*#`~^&"
    private const val DRAFT_MAX_SYMBOL_RATIO = 0.02
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.copy

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Leveragers: the cases of `messageCopy.test.ts` on Element Web and of `MessageCopyTests` in the iOS app. */
class MessageCopyTest {
    // Plain text

    @Test
    fun `paragraphs stay apart and the line breaks inside a paragraph are kept`() {
        val copy = MessageCopy.of("", "<p>Bonjour Marc,</p>\n<p>Merci pour ton retour.<br />\nJe te propose jeudi 10h.</p>\n<p>Olivier</p>")
        assertThat(copy.text).isEqualTo("Bonjour Marc,\n\nMerci pour ton retour.\nJe te propose jeudi 10h.\n\nOlivier")
        assertThat(copy.html).isEqualTo("<p>Bonjour Marc,</p>\n<p>Merci pour ton retour.<br>\nJe te propose jeudi 10h.</p>\n<p>Olivier</p>")
    }

    @Test
    fun `list numbers and bullets are written out, from the list's start, nested lists indented`() {
        val copy = MessageCopy.of("", "<p>À faire</p><ol start=\"3\"><li>Relancer Marc</li><li>Devis<ul><li>prix</li><li>délais</li></ul></li></ol>")
        assertThat(copy.text).isEqualTo("À faire\n\n3. Relancer Marc\n4. Devis\n   - prix\n   - délais")
    }

    @Test
    fun `a block keeps its lines and its indentation`() {
        val copy = MessageCopy.of("", "<p>Brouillon :</p><pre><code>Bonjour Marc,\n\n  Merci.\n</code></pre>")
        assertThat(copy.text).isEqualTo("Brouillon :\n\nBonjour Marc,\n\n  Merci.")
    }

    @Test
    fun `a paragraph without a line break is one line, as the app shows it`() {
        assertThat(MessageCopy.of("", "<p>une\nseule   ligne</p>").text).isEqualTo("une seule ligne")
    }

    @Test
    fun `a link is followed by its address unless its text is the address, a mention is plain text`() {
        val copy = MessageCopy.of(
            "",
            "<p><a href=\"https://exemple.fr/devis\">le devis</a>, <a href=\"https://exemple.fr\">https://exemple.fr</a>, " +
                "<a href=\"mailto:marc@exemple.fr\">Marc</a>, <a href=\"https://matrix.to/#/@kimi:localhost\">Kimi</a></p>",
        )
        assertThat(copy.text).isEqualTo("le devis (https://exemple.fr/devis), https://exemple.fr, Marc (marc@exemple.fr), Kimi")
        assertThat(copy.html).isEqualTo(
            "<p><a href=\"https://exemple.fr/devis\">le devis</a>, <a href=\"https://exemple.fr\">https://exemple.fr</a>, " +
                "<a href=\"mailto:marc@exemple.fr\">Marc</a>, Kimi</p>"
        )
    }

    @Test
    fun `a table gives one line per row`() {
        val copy = MessageCopy.of("", "<table><thead><tr><th>Nom</th><th>Prix</th></tr></thead><tbody><tr><td>A</td><td>10 €</td></tr></tbody></table>")
        assertThat(copy.text).isEqualTo("Nom | Prix\nA | 10 €")
    }

    @Test
    fun `a message sent as plain text is copied as it is, its line breaks kept in the HTML, which is escaped`() {
        val copy = MessageCopy.of("Bonjour <b>&\n\nMerci.\n  Olivier", html = null)
        assertThat(copy.text).isEqualTo("Bonjour <b>&\n\nMerci.\n  Olivier")
        assertThat(copy.html).isEqualTo("<p>Bonjour &lt;b&gt;&amp;<br><br>Merci.<br>  Olivier</p>")
    }

    @Test
    fun `the quote of the replied-to message is left out`() {
        val copy = MessageCopy.of(
            "",
            "<mx-reply><blockquote><a href=\"https://matrix.to/#/!r:l/\$e\">En réponse à</a> message cité</blockquote></mx-reply>la réponse"
        )
        assertThat(copy.text).isEqualTo("la réponse")
        assertThat(copy.html).isEqualTo("la réponse")
    }

    // HTML

    @Test
    fun `bold, italics, underline, strikethrough and links are kept, with no class or style of the app`() {
        val copy = MessageCopy.of(
            "",
            "<p class=\"x\" style=\"color:red\"><strong>Gras</strong>, <em>italique</em>, <u>souligné</u>, " +
                "<del>barré</del>, <a href=\"https://exemple.fr\" class=\"y\">lien</a>, <code>npm run</code></p>",
        )
        assertThat(copy.html).isEqualTo(
            "<p><strong>Gras</strong>, <em>italique</em>, <u>souligné</u>, <s>barré</s>, <a href=\"https://exemple.fr\">lien</a>, npm run</p>"
        )
        assertThat(copy.text).isEqualTo("Gras, italique, souligné, barré, lien (https://exemple.fr), npm run")
    }

    @Test
    fun `titles become bold paragraphs, lists keep their start and their nesting`() {
        val copy = MessageCopy.of("", "<h2>Titre</h2><ol start=\"3\"><li>un<ul><li>a</li></ul></li><li>deux</li></ol>")
        assertThat(copy.html).isEqualTo("<p><strong>Titre</strong></p><ol start=\"3\"><li>un<ul><li>a</li></ul></li><li>deux</li></ol>")
        assertThat(copy.text).isEqualTo("Titre\n\n3. un\n   - a\n4. deux")
    }

    @Test
    fun `a draft block becomes an ordinary paragraph`() {
        val copy = MessageCopy.of("", "<pre><code>Bonjour,\n\nMerci.\n</code></pre>")
        assertThat(copy.html).isEqualTo("<p>Bonjour,<br><br>Merci.</p>")
        assertThat(copy.text).isEqualTo("Bonjour,\n\nMerci.")
    }

    @Test
    fun `a code block stays a bare block, without the language or the highlighting`() {
        val copy = MessageCopy.of("", "<pre><code class=\"language-python\"><span class=\"hljs\">print</span>(1 &lt; 2)\n</code></pre>")
        assertThat(copy.html).isEqualTo("<pre>print(1 &lt; 2)</pre>")
        assertThat(copy.text).isEqualTo("print(1 < 2)")
    }

    @Test
    fun `links that are not web or email addresses are dropped`() {
        assertThat(MessageCopy.of("", "<p><a href=\"javascript:alert(1)\">piège</a></p>").html).isEqualTo("<p>piège</p>")
    }

    @Test
    fun `tables have a simple border and no style`() {
        val copy = MessageCopy.of("", "<table class=\"t\"><tbody><tr><td data-label=\"Nom\">A</td></tr></tbody></table>")
        assertThat(copy.html).isEqualTo("<table border=\"1\" cellpadding=\"6\" cellspacing=\"0\"><tbody><tr><td>A</td></tr></tbody></table>")
    }
}

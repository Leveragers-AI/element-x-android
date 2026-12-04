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
import io.element.android.libraries.htmlrenderer.api.HeaderNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

class MarkdownSectionsTest {
    private val title = HeaderNode(level = 1, text = AnnotatedString("Title"))
    private val intro = ParagraphNode(AnnotatedString("Intro"))
    private val next = HeaderNode(level = 2, text = AnnotatedString("Next"))
    private val body = ParagraphNode(AnnotatedString("Body"))

    @Test
    fun `each block is a section, a heading staying with the block above it`() {
        val sections = DocumentNode(persistentListOf(title, intro, next, body)).sections()
        assertThat(sections).containsExactly(
            DocumentNode(persistentListOf(title)),
            DocumentNode(persistentListOf(intro, next)),
            DocumentNode(persistentListOf(body)),
        ).inOrder()
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import androidx.compose.runtime.Immutable
import io.element.android.libraries.htmlrenderer.api.DocumentNode

/**
 * Leveragers: a file shown formatted in the media viewer rather than as raw text or as a file to open elsewhere, as in
 * the iOS app (FormattedDocumentRenderer.swift).
 */
@Immutable
sealed interface FormattedDocument {
    /** A Markdown file, drawn with the message styles. */
    data class Markdown(val node: DocumentNode) : FormattedDocument

    /** The formats shown formatted, going by the file's extension. */
    enum class Kind(val extensions: Set<String>) {
        MARKDOWN(setOf("md", "markdown", "mdown", "mkd", "mkdn"));

        companion object {
            fun of(filename: String): Kind? {
                val extension = filename.substringAfterLast('.', missingDelimiterValue = "").lowercase()
                return entries.firstOrNull { extension in it.extensions }
            }
        }
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Leveragers: the type of a file as Element Web's file card names it (PDF, MD, CSV…), with the colour of its band, as
 * in the iOS app (LeveragersFileTypeIcon.swift).
 *
 * @property label the name of the type, shown in the band.
 * @property color the colour of the band.
 */
@Immutable
data class LeveragersFileType(
    val label: String,
    val color: Color,
) {
    private data class Known(
        val label: String,
        val color: Long,
        val extensions: Set<String>,
        val mimeTypes: Set<String>,
    )

    companion object {
        // The table of Element Web's `icons.tsx`.
        private val knownTypes = listOf(
            Known("PDF", 0xFFD64541, setOf("pdf"), setOf("application/pdf")),
            Known("MD", 0xFF3B5BA9, setOf("md", "markdown"), setOf("text/markdown")),
            Known("CSV", 0xFF1F8A4C, setOf("csv", "tsv"), setOf("text/csv", "text/tab-separated-values")),
            Known(
                "XLS",
                0xFF1F8A4C,
                setOf("xls", "xlsx", "ods"),
                setOf(
                    "application/vnd.ms-excel",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                    "application/vnd.oasis.opendocument.spreadsheet",
                ),
            ),
            Known("JSON", 0xFFB7791F, setOf("json"), setOf("application/json")),
            Known("HTML", 0xFFC2541B, setOf("html", "htm"), setOf("text/html")),
            Known(
                "DOC",
                0xFF2B6CD4,
                setOf("doc", "docx", "odt", "rtf"),
                setOf(
                    "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "application/vnd.oasis.opendocument.text",
                    "application/rtf",
                ),
            ),
            Known(
                "PPT",
                0xFFC2541B,
                setOf("ppt", "pptx", "odp", "key"),
                setOf(
                    "application/vnd.ms-powerpoint",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                    "application/vnd.oasis.opendocument.presentation",
                ),
            ),
            Known(
                "ZIP",
                0xFF6D4BC2,
                setOf("zip", "rar", "7z", "tar", "gz", "tgz"),
                setOf("application/zip", "application/x-zip-compressed", "application/x-7z-compressed", "application/gzip"),
            ),
            Known("TXT", 0xFF5E6470, setOf("txt", "log"), setOf("text/plain")),
        )
        private const val OTHER_COLOR = 0xFF5E6470
        private const val IMAGE_COLOR = 0xFF0F7C80
        private val imageExtensions = setOf("png", "jpg", "jpeg", "gif", "webp", "svg", "heic", "avif", "bmp", "tif", "tiff")
        private val shortExtension = Regex("[a-z0-9]{1,4}")

        /** The type of the file, from its name first, then its MIME type; null when neither tells, Element's icon shows. */
        fun from(filename: String, mimeType: String?): LeveragersFileType? {
            val extension = filename.substringAfterLast('.', missingDelimiterValue = "").lowercase().takeIf { it.isNotEmpty() }
            val type = mimeType?.substringBefore(';')?.trim()?.lowercase()
            val known = knownTypes.firstOrNull { extension != null && extension in it.extensions }
                ?: knownTypes.firstOrNull { type != null && type in it.mimeTypes }
            return when {
                known != null -> LeveragersFileType(known.label, Color(known.color))
                extension != null && extension in imageExtensions -> {
                    LeveragersFileType(if (extension == "jpeg") "JPG" else extension.take(4).uppercase(), Color(IMAGE_COLOR))
                }
                type?.startsWith("image/") == true -> LeveragersFileType("IMG", Color(IMAGE_COLOR))
                extension != null && shortExtension.matches(extension) -> LeveragersFileType(extension.uppercase(), Color(OTHER_COLOR))
                else -> null
            }
        }
    }
}

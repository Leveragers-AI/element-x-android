/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LeveragersFileTypeTest {
    @Test
    fun `a file's type comes from its extension, as on Element Web`() {
        mapOf(
            "export-crm.json" to "JSON",
            "Notes.MARKDOWN" to "MD",
            "table.tsv" to "CSV",
            "budget.xlsx" to "XLS",
            "photo.jpeg" to "JPG",
            "image.tiff" to "TIFF",
            "relance-devis.py" to "PY",
        ).forEach { (filename, label) ->
            assertThat(LeveragersFileType.from(filename, mimeType = null)?.label).isEqualTo(label)
        }
    }

    @Test
    fun `without a known extension, the MIME type tells the type`() {
        assertThat(LeveragersFileType.from("export", "application/pdf; charset=binary")?.label).isEqualTo("PDF")
        assertThat(LeveragersFileType.from("scan", "image/png")?.label).isEqualTo("IMG")
    }

    @Test
    fun `without an extension or a known MIME type, there is no type`() {
        assertThat(LeveragersFileType.from("archive", "application/octet-stream")).isNull()
        assertThat(LeveragersFileType.from("data.backup", null)).isNull()
    }
}

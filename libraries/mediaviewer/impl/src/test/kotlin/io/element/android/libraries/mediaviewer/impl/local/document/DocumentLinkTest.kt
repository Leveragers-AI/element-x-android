/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DocumentLinkTest {
    @Test
    fun `a link whose text is an address on another site asks first`() {
        assertThat(DocumentLink.opensWithoutAsking(url = "https://evil.example", text = "https://mybank.fr")).isFalse()
    }

    @Test
    fun `a link whose text is its own address or plain words opens`() {
        assertThat(DocumentLink.opensWithoutAsking(url = "https://example.com/a", text = "https://example.com")).isTrue()
        assertThat(DocumentLink.opensWithoutAsking(url = "https://example.com", text = "the report")).isTrue()
        assertThat(DocumentLink.opensWithoutAsking(url = "mailto:a@example.com", text = "write to us")).isTrue()
    }

    @Test
    fun `an address with a right-to-left override asks first`() {
        assertThat(DocumentLink.opensWithoutAsking(url = "https://example.com/‮fdp.exe", text = "report")).isFalse()
    }
}

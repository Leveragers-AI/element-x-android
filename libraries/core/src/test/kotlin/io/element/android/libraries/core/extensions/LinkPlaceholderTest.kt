/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.core.extensions

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkPlaceholderTest {
    @Test
    fun `a help link's placeholder goes with the space before it and a doubled full stop`() {
        assertEquals(
            "Changes won't affect past messages, only new ones.",
            "Changes won't affect past messages, only new ones. {link}".removeLinkPlaceholder(),
        )
        assertEquals(
            "It is required for backup of chats and digital identity.",
            "It is required for backup of chats and digital identity. {link}.".removeLinkPlaceholder(),
        )
        assertEquals("Read more here", "Read more {link} here".removeLinkPlaceholder())
        assertEquals("No placeholder.", "No placeholder.".removeLinkPlaceholder())
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local.document

import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.core.extensions.containsRtLOverride
import java.net.URI

/**
 * Leveragers: whether a link of a formatted document opens without asking, by the rule of the links in messages
 * (DefaultLinkChecker in features/messages, which this module can't depend on): not when its address holds a
 * right-to-left override, nor when its text is an address on another host than the one it leads to, as in
 * `[https://mybank.fr](https://evil.example)`.
 */
internal object DocumentLink {
    fun opensWithoutAsking(url: String, text: String): Boolean {
        if (url.containsRtLOverride()) return false
        val textUrl = tryOrNull { URI(text).toURL() }
        val urlUrl = tryOrNull { URI(url).toURL() }
        return textUrl == null || urlUrl == null || textUrl.host == urlUrl.host
    }
}

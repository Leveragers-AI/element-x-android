/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.core.extensions

/**
 * Leveragers: a stand-in for a link in a sentence, to remove it with [removeLinkPlaceholder].
 */
const val LINK_PLACEHOLDER = "{link}"

/**
 * Leveragers: removes the placeholder of a help link ending a sentence, with the spaces before it, and a full stop after
 * it that would double the sentence's own, as in the iOS app (`removeLinkPlaceholder`).
 */
fun String.removeLinkPlaceholder(placeholder: String = LINK_PLACEHOLDER): String {
    val index = indexOf(placeholder)
    if (index < 0) return this
    var start = index
    var end = index + placeholder.length
    while (start > 0 && this[start - 1].isWhitespace()) {
        start--
    }
    val doublesFullStop = getOrNull(end) == '.' && getOrNull(start - 1) == '.'
    if (doublesFullStop) {
        end++
    }
    return removeRange(start, end)
}

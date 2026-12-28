/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.search

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.RoomScope

/**
 * Leveragers: the last search made in the room, picked up again when the search is reopened. It is forgotten when the room is left.
 */
@SingleIn(RoomScope::class)
@Inject
class RoomSearchMemory {
    var query: String = ""
}

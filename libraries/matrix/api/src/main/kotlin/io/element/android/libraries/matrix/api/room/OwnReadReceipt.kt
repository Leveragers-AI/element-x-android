/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.room

import io.element.android.libraries.matrix.api.core.EventId

/**
 * Leveragers: the latest message the user has read in a room, on any of their devices.
 *
 * @property eventId the message, null when nothing was ever read in the room.
 * @property timestamp when it was read, in milliseconds since the epoch.
 */
data class OwnReadReceipt(
    val eventId: EventId?,
    val timestamp: Long,
)

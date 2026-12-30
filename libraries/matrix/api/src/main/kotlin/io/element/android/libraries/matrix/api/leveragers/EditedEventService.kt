/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.leveragers

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId

/** Leveragers: the search finds an edited message by its last edit, which isn't an item of the timeline: the message it replaces is. */
fun interface EditedEventService {
    /** The message that [eventId] edits, `null` when it isn't an edit or when it can't be read. */
    suspend fun editedEventId(roomId: RoomId, eventId: EventId): EventId?
}

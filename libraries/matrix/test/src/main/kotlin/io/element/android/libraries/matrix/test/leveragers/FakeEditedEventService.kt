/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.leveragers

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.leveragers.EditedEventService

class FakeEditedEventService(
    private val editedEventIdResult: (RoomId, EventId) -> EventId? = { _, _ -> null },
) : EditedEventService {
    override suspend fun editedEventId(roomId: RoomId, eventId: EventId): EventId? = editedEventIdResult(roomId, eventId)
}

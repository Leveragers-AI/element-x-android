/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.coroutines.test.TestScope

class FakeUnreadFromStore(
    private val readResult: suspend (RoomId) -> EventId? = { lambdaError() },
    private val writeResult: suspend (RoomId, EventId) -> Result<Unit> = { _, _ -> lambdaError() },
    private val clearResult: suspend (RoomId) -> Result<Unit> = { lambdaError() },
) : UnreadFromStore {
    override suspend fun read(roomId: RoomId): EventId? = readResult(roomId)
    override suspend fun write(roomId: RoomId, eventId: EventId): Result<Unit> = writeResult(roomId, eventId)
    override suspend fun clear(roomId: RoomId): Result<Unit> = clearResult(roomId)
}

fun TestScope.anUnreadFromHere(
    room: JoinedRoom,
    store: UnreadFromStore = FakeUnreadFromStore(),
) = UnreadFromHere(
    room = room,
    store = store,
    roomCoroutineScope = backgroundScope,
)

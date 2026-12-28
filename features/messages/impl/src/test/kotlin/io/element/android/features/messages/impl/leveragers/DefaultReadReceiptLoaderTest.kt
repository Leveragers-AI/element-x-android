/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.OwnReadReceipt
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultReadReceiptLoaderTest {
    private val roomListService = FakeRoomListService()

    @Test
    fun `the receipt is only loaded once the app has caught up with the server`() = runTest {
        val receipt = OwnReadReceipt(AN_EVENT_ID, 1L)
        val result = async { createLoader(Result.success(receipt)).load() }
        advanceUntilIdle()
        assertThat(result.isCompleted).isFalse()

        roomListService.postState(RoomListService.State.Running)
        assertThat(result.await()).isEqualTo(receipt)
    }

    @Test
    fun `the receipt is unknown when it can't be loaded`() = runTest {
        roomListService.postState(RoomListService.State.Running)
        assertThat(createLoader(Result.failure(AN_EXCEPTION)).load()).isNull()
    }

    private fun createLoader(result: Result<OwnReadReceipt>) = DefaultReadReceiptLoader(
        room = FakeJoinedRoom(baseRoom = FakeBaseRoom(loadOwnReadReceiptResult = { result })),
        matrixClient = FakeMatrixClient(roomListService = roomListService),
    )
}

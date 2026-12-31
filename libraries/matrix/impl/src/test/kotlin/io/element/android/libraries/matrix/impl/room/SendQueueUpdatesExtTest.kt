/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.SendQueueUpdate
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiRoom
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiTaskHandle
import io.element.android.libraries.matrix.test.A_TRANSACTION_ID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.matrix.rustcomponents.sdk.QueueWedgeError
import org.matrix.rustcomponents.sdk.RoomSendQueueUpdate
import org.matrix.rustcomponents.sdk.SendQueueListener

@OptIn(ExperimentalCoroutinesApi::class)
class SendQueueUpdatesExtTest {
    @Test
    fun `the events which were already waiting to be sent aren't given as new ones`() = runTest {
        var listener: SendQueueListener? = null
        val room = FakeFfiRoom(
            subscribeToSendQueueUpdatesLambda = {
                listener = it
                it.onUpdate(RoomSendQueueUpdate.NewLocalEvent("waiting"))
                FakeFfiTaskHandle()
            }
        )
        room.sendQueueUpdates().test {
            runCurrent()
            listener!!.onUpdate(RoomSendQueueUpdate.NewLocalEvent(A_TRANSACTION_ID.value))
            assertThat(awaitItem()).isEqualTo(SendQueueUpdate.NewLocalEvent(A_TRANSACTION_ID))
        }
    }

    @Test
    fun `map SendError keeps isRecoverable`() {
        listOf(true, false).forEach { isRecoverable ->
            val update = RoomSendQueueUpdate.SendError(
                transactionId = A_TRANSACTION_ID.value,
                error = QueueWedgeError.GenericApiError("An error"),
                isRecoverable = isRecoverable,
            )
            assertThat(update.map()).isEqualTo(
                SendQueueUpdate.SendError(A_TRANSACTION_ID, isRecoverable = isRecoverable)
            )
        }
    }
}

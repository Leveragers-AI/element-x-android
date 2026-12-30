/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class DefaultEditedEventServiceTest {
    @Test
    fun `an edit gives the message it replaces, even when it is encrypted`() = runTest {
        val event = """{"type":"m.room.encrypted","content":{"ciphertext":"abc",
            |"m.relates_to":{"rel_type":"m.replace","event_id":"${AN_EVENT_ID_2.value}"}}}""".trimMargin()
        assertThat(editedEventIdOf(event)).isEqualTo(AN_EVENT_ID_2)
    }

    @Test
    fun `an event that isn't an edit gives nothing`() = runTest {
        val inThread = """{"content":{"m.relates_to":{"rel_type":"m.thread","event_id":"${AN_EVENT_ID_2.value}"}}}"""
        listOf(inThread, """{"content":{"body":"Hello"}}""", """{"content":{"m.relates_to":{"rel_type":"m.replace"}}}""", "[]", "not JSON").forEach {
            assertThat(editedEventIdOf(it)).isNull()
        }
    }

    @Test
    fun `an event that can't be read gives nothing`() = runTest {
        val service = DefaultEditedEventService(FakeEventServer { throw IOException("Offline") })
        assertThat(service.editedEventId(A_ROOM_ID, AN_EVENT_ID)).isNull()
    }

    private suspend fun editedEventIdOf(event: String) = DefaultEditedEventService(FakeEventServer { event }).editedEventId(A_ROOM_ID, AN_EVENT_ID)

    private class FakeEventServer(private val event: () -> String) : RoomAgentServer {
        override suspend fun getEvent(roomId: RoomId, eventId: EventId): String {
            assertThat(roomId).isEqualTo(A_ROOM_ID)
            assertThat(eventId).isEqualTo(AN_EVENT_ID)
            return event()
        }

        override suspend fun getStateEvent(roomId: RoomId, type: String, stateKey: String): String? = lambdaError()
        override suspend fun getJoinedMembers(roomId: RoomId): String = lambdaError()
        override suspend fun putStateEvent(roomId: RoomId, type: String, stateKey: String, content: String): Unit = lambdaError()
        override fun now(): Long = lambdaError()
        override fun elapsed(): Long = lambdaError()
    }
}

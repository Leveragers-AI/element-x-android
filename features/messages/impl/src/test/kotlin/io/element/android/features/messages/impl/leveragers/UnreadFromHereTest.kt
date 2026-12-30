/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.TransactionId
import io.element.android.libraries.matrix.api.room.SendQueueUpdate
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.RedactedContent
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_TRANSACTION_ID
import io.element.android.libraries.matrix.test.A_UNIQUE_ID
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UnreadFromHereTest {
    private val writeOk = FakeUnreadFromStore(readResult = { AN_EVENT_ID }, writeResult = { _, _ -> Result.success(Unit) })

    @Test
    fun `a room which isn't marked as unread opens without any request`() = runTest {
        val room = aRoom(isMarkedUnread = false)
        // This store fails the test when it's called
        val sut = anUnreadFromHere(room, FakeUnreadFromStore())
        assertThat(sut.canSendReceipt()).isTrue()
        assertThat(sut.eventToOpen(requestedEventId = null)).isNull()
        sut.clearMark()
        assertThat(sut.firstUnreadEventId.value).isNull()
        assertThat(room.baseRoom.setUnreadFlagCalls).containsExactly(false)
        assertThat(sut.leave()).isTrue()
    }

    @Test
    fun `a marked room opens on the message, only once, and its mark is cleared after it was read`() = runTest {
        val reading = CompletableDeferred<EventId?>()
        val room = aRoom()
        val sut = anUnreadFromHere(room, FakeUnreadFromStore(readResult = { reading.await() }))
        backgroundScope.launch { sut.clearMark() }
        runCurrent()
        assertThat(room.baseRoom.setUnreadFlagCalls).isEmpty()
        reading.complete(AN_EVENT_ID)
        runCurrent()
        assertThat(room.baseRoom.setUnreadFlagCalls).containsExactly(false)
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID)
        assertThat(sut.eventToOpen(requestedEventId = null)).isEqualTo(AN_EVENT_ID)
        assertThat(sut.eventToOpen(requestedEventId = null)).isNull()
        assertThat(sut.canSendReceipt()).isTrue()
        assertThat(sut.leave()).isTrue()
    }

    @Test
    fun `a link to another message wins`() = runTest {
        val sut = anUnreadFromHere(aRoom(), writeOk)
        assertThat(sut.eventToOpen(requestedEventId = AN_EVENT_ID_2)).isNull()
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID)
    }

    @Test
    fun `a message asked for during the reading wins`() = runTest {
        val reading = CompletableDeferred<EventId?>()
        val sut = anUnreadFromHere(aRoom(), FakeUnreadFromStore(readResult = { reading.await() }))
        val eventToOpen = async { sut.eventToOpen(requestedEventId = null) }
        runCurrent()
        sut.skipEventToOpen()
        reading.complete(AN_EVENT_ID)
        assertThat(eventToOpen.await()).isNull()
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID)
    }

    @Test
    fun `the room opens normally after 5 seconds without an answer`() = runTest {
        val room = aRoom()
        val sut = anUnreadFromHere(room, FakeUnreadFromStore(readResult = { awaitCancellation() }))
        assertThat(sut.eventToOpen(requestedEventId = null)).isNull()
        assertThat(currentTime).isEqualTo(5_000)
        sut.clearMark()
        assertThat(room.baseRoom.setUnreadFlagCalls).containsExactly(false)
        assertThat(sut.firstUnreadEventId.value).isNull()
    }

    @Test
    fun `the room opens normally when the message can't be loaded`() = runTest {
        val sut = anUnreadFromHere(aRoom(canLoadEvent = false), writeOk)
        assertThat(sut.eventToOpen(requestedEventId = null)).isNull()
        assertThat(sut.firstUnreadEventId.value).isNull()
        assertThat(sut.canSendReceipt()).isTrue()
    }

    @Test
    fun `receipts are held during the reading, then dropped if the room opens on a message`() = runTest {
        val reading = CompletableDeferred<EventId?>()
        val sut = anUnreadFromHere(aRoom(), FakeUnreadFromStore(readResult = { reading.await() }))
        val held = async { sut.canSendReceipt() }
        runCurrent()
        assertThat(held.isCompleted).isFalse()
        reading.complete(AN_EVENT_ID)
        assertThat(held.await()).isFalse()
        assertThat(sut.canSendReceipt()).isTrue()
    }

    @Test
    fun `receipts held during the reading are sent if the room opens normally`() = runTest {
        val reading = CompletableDeferred<EventId?>()
        val sut = anUnreadFromHere(aRoom(), FakeUnreadFromStore(readResult = { reading.await() }))
        val held = async { sut.canSendReceipt() }
        runCurrent()
        reading.complete(null)
        assertThat(held.await()).isTrue()
    }

    @Test
    fun `a room left during the reading keeps its mark`() = runTest {
        val reading = CompletableDeferred<EventId?>()
        val room = aRoom()
        val sut = anUnreadFromHere(room, FakeUnreadFromStore(readResult = { reading.await() }))
        backgroundScope.launch { sut.clearMark() }
        runCurrent()
        assertThat(sut.leave()).isFalse()
        reading.complete(AN_EVENT_ID)
        runCurrent()
        assertThat(room.baseRoom.setUnreadFlagCalls).isEmpty()
    }

    @Test
    fun `once the room is marked, no receipt is sent and coming back from another screen keeps the mark`() = runTest {
        val room = aRoom(isMarkedUnread = false)
        val sut = anUnreadFromHere(room, writeOk)
        assertThat(sut.mark(AN_EVENT_ID_2).isSuccess).isTrue()
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID_2)
        assertThat(sut.canSendReceipt()).isFalse()
        sut.clearMark()
        assertThat(room.baseRoom.setUnreadFlagCalls).isEmpty()
        assertThat(sut.eventToOpen(requestedEventId = null)).isNull()
        assertThat(sut.leave()).isFalse()
        // The next visit of the room has its own instance
        val nextVisit = anUnreadFromHere(aRoom(), writeOk)
        assertThat(nextVisit.eventToOpen(requestedEventId = null)).isEqualTo(AN_EVENT_ID)
        assertThat(nextVisit.canSendReceipt()).isTrue()
    }

    @Test
    fun `no receipt is sent while the room is being marked`() = runTest {
        val writing = CompletableDeferred<Result<Unit>>()
        val sut = anUnreadFromHere(aRoom(isMarkedUnread = false), FakeUnreadFromStore(writeResult = { _, _ -> writing.await() }))
        val marking = async { sut.mark(AN_EVENT_ID) }
        runCurrent()
        assertThat(sut.canSendReceipt()).isFalse()
        writing.complete(Result.failure(AN_EXCEPTION))
        assertThat(marking.await().isFailure).isTrue()
        // It failed: the receipts go on, and there is no line
        assertThat(sut.canSendReceipt()).isTrue()
        assertThat(sut.firstUnreadEventId.value).isNull()
        assertThat(sut.leave()).isTrue()
    }

    @Test
    fun `marking the room during the reading wins over the message which was read`() = runTest {
        val reading = CompletableDeferred<EventId?>()
        val room = aRoom()
        val sut = anUnreadFromHere(room, FakeUnreadFromStore(readResult = { reading.await() }, writeResult = { _, _ -> Result.success(Unit) }))
        backgroundScope.launch { sut.clearMark() }
        runCurrent()
        sut.mark(AN_EVENT_ID_2)
        reading.complete(AN_EVENT_ID)
        runCurrent()
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID_2)
        assertThat(sut.eventToOpen(requestedEventId = null)).isNull()
        assertThat(room.baseRoom.setUnreadFlagCalls).isEmpty()
    }

    @Test
    fun `marking as read forgets the mark and the line`() = runTest {
        val sut = anUnreadFromHere(aRoom(isMarkedUnread = false), writeOk)
        sut.mark(AN_EVENT_ID)
        sut.forget()
        assertThat(sut.firstUnreadEventId.value).isNull()
        assertThat(sut.canSendReceipt()).isTrue()
        assertThat(sut.leave()).isTrue()
    }

    @Test
    fun `sending a message in a room marked meanwhile lifts the line and the mark, on the homeserver too`() = runTest {
        val timelineItems = MutableStateFlow(listOf(anItem(AN_EVENT_ID)))
        val room = aRoom(isMarkedUnread = false, timelineItems = timelineItems)
        val clearedRooms = mutableListOf<RoomId>()
        val store = FakeUnreadFromStore(
            writeResult = { _, _ -> Result.success(Unit) },
            clearResult = {
                clearedRooms.add(it)
                Result.success(Unit)
            },
        )
        val sut = anUnreadFromHere(room, store)
        // Each time the room is marked
        for (transactionId in listOf(TransactionId("first"), TransactionId("second"))) {
            clearedRooms.clear()
            sut.mark(AN_EVENT_ID)
            runCurrent()
            room.givenSendQueueUpdate(SendQueueUpdate.NewLocalEvent(transactionId))
            timelineItems.value += anItem(eventId = null, transactionId = transactionId)
            runCurrent()
            assertThat(sut.firstUnreadEventId.value).isNull()
            assertThat(sut.canSendReceipt()).isTrue()
            assertThat(clearedRooms).containsExactly(room.roomId)
        }
        assertThat(sut.leave()).isTrue()
    }

    @Test
    fun `a message is recognised even when it only shows once it's sent`() = runTest {
        val timelineItems = MutableStateFlow(listOf(anItem(AN_EVENT_ID)))
        val room = aRoom(isMarkedUnread = false, timelineItems = timelineItems)
        val sut = anUnreadFromHere(room, FakeUnreadFromStore(writeResult = { _, _ -> Result.success(Unit) }, clearResult = { Result.success(Unit) }))
        sut.mark(AN_EVENT_ID)
        runCurrent()
        room.givenSendQueueUpdate(SendQueueUpdate.NewLocalEvent(A_TRANSACTION_ID))
        room.givenSendQueueUpdate(SendQueueUpdate.SentEvent(A_TRANSACTION_ID, AN_EVENT_ID_2))
        timelineItems.value += anItem(AN_EVENT_ID_2)
        runCurrent()
        assertThat(sut.firstUnreadEventId.value).isNull()
    }

    @Test
    fun `sending a message in a room opened on its mark lifts the line, without another request`() = runTest {
        val timelineItems = MutableStateFlow(listOf(anItem(AN_EVENT_ID)))
        val room = aRoom(timelineItems = timelineItems)
        // This store fails the test when the mark is cleared: it already was, when the room was opened
        val sut = anUnreadFromHere(room, writeOk)
        sut.clearMark()
        runCurrent()
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID)
        room.givenSendQueueUpdate(SendQueueUpdate.NewLocalEvent(A_TRANSACTION_ID))
        timelineItems.value += anItem(eventId = null, transactionId = A_TRANSACTION_ID)
        runCurrent()
        assertThat(sut.firstUnreadEventId.value).isNull()
        assertThat(room.baseRoom.setUnreadFlagCalls).containsExactly(false)
    }

    @Test
    fun `a reaction, an edit, a deletion or somebody else's message keeps the mark and the line`() = runTest {
        val timelineItems = MutableStateFlow(listOf(anItem(AN_EVENT_ID)))
        val room = aRoom(isMarkedUnread = false, timelineItems = timelineItems)
        // This store fails the test when the mark is cleared
        val sut = anUnreadFromHere(room, writeOk)
        sut.mark(AN_EVENT_ID)
        runCurrent()
        // They are sent too, but only change the item of the message
        room.givenSendQueueUpdate(SendQueueUpdate.NewLocalEvent(A_TRANSACTION_ID))
        timelineItems.value = listOf(anItem(AN_EVENT_ID, content = RedactedContent(threadInfo = null)))
        room.givenSendQueueUpdate(SendQueueUpdate.SentEvent(A_TRANSACTION_ID, EventId("\$reaction")))
        timelineItems.value += anItem(AN_EVENT_ID_2)
        runCurrent()
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID)
        assertThat(sut.canSendReceipt()).isFalse()
        assertThat(sut.leave()).isFalse()
    }

    @Test
    fun `a message which was already waiting to be sent keeps the mark`() = runTest {
        val timelineItems = MutableStateFlow(listOf(anItem(eventId = null, transactionId = A_TRANSACTION_ID)))
        val room = aRoom(isMarkedUnread = false, timelineItems = timelineItems)
        val sut = anUnreadFromHere(room, writeOk)
        sut.mark(AN_EVENT_ID)
        runCurrent()
        room.givenSendQueueUpdate(SendQueueUpdate.SentEvent(A_TRANSACTION_ID, AN_EVENT_ID_2))
        timelineItems.value = listOf(anItem(AN_EVENT_ID_2))
        runCurrent()
        assertThat(sut.firstUnreadEventId.value).isEqualTo(AN_EVENT_ID)
        assertThat(sut.leave()).isFalse()
    }

    private fun anItem(eventId: EventId?, transactionId: TransactionId? = null, content: EventContent = aMessageContent()) = MatrixTimelineItem.Event(
        uniqueId = A_UNIQUE_ID,
        event = anEventTimelineItem(transactionId = transactionId, content = content).copy(eventId = eventId),
    )

    private fun TestScope.aRoom(
        isMarkedUnread: Boolean = true,
        canLoadEvent: Boolean = true,
        timelineItems: Flow<List<MatrixTimelineItem>> = emptyFlow(),
    ) = FakeJoinedRoom(
        liveTimeline = FakeTimeline(timelineItems = timelineItems),
        baseRoom = FakeBaseRoom(
            initialRoomInfo = aRoomInfo(isMarkedUnread = isMarkedUnread),
            threadRootIdForEventResult = { if (canLoadEvent) Result.success(null) else Result.failure(AN_EXCEPTION) },
        ),
        roomCoroutineScope = backgroundScope,
    )
}

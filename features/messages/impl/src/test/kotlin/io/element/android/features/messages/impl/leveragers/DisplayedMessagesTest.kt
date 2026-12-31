/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.room.OwnReadReceipt
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.EventContent
import io.element.android.libraries.matrix.api.timeline.item.event.MembershipChange
import io.element.android.libraries.matrix.api.timeline.item.event.RoomMembershipContent
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

private val LATEST = EventId("\$latest")

class DisplayedMessagesTest {
    // Oldest first, the time of each event is its number
    private val events = MutableStateFlow(listOf(message(1), message(2), message(3)))
    private var receipt = OwnReadReceipt(id(1), 1L)

    @Test
    fun `the room is read up to its latest event when the last message was displayed`() = runTest {
        val sut = createDisplayedMessages()
        sut.display(3)
        assertThat(sut.eventToMarkAsRead()).isEqualTo(LATEST)
        // Reading higher up afterwards changes nothing
        sut.display(1)
        assertThat(sut.eventToMarkAsRead()).isEqualTo(LATEST)
    }

    @Test
    fun `a reply which arrived below what was displayed stays unread`() = runTest {
        val sut = createDisplayedMessages()
        sut.display(3)
        events.value += listOf(message(4), message(5))
        assertThat(sut.eventToMarkAsRead()).isEqualTo(id(3))
        // Scrolling down to the first one only
        sut.display(4)
        assertThat(sut.eventToMarkAsRead()).isEqualTo(id(4))
        sut.display(5)
        assertThat(sut.eventToMarkAsRead()).isEqualTo(LATEST)
    }

    @Test
    fun `what isn't a message from somebody else doesn't keep the room unread`() = runTest {
        val sut = createDisplayedMessages()
        sut.display(3)
        events.value += listOf(event(4, RoomMembershipContent(A_USER_ID, null, MembershipChange.JOINED, null)), message(5, isOwn = true))
        assertThat(sut.eventToMarkAsRead()).isEqualTo(LATEST)
    }

    @Test
    fun `an older message found by a search in a room already read changes nothing`() = runTest {
        receipt = OwnReadReceipt(id(3), 3L)
        val sut = createDisplayedMessages()
        sut.display(1)
        assertThat(sut.eventToMarkAsRead()).isEqualTo(LATEST)
        events.value += message(4)
        // The receipt must not go back to the first message
        assertThat(sut.eventToMarkAsRead()).isNull()
    }

    @Test
    fun `an older message found by a search changes nothing, when what was read last isn't shown in the timeline`() = runTest {
        receipt = OwnReadReceipt(EventId("\$edit"), 3L)
        val sut = createDisplayedMessages(numUnreadMessages = 0)
        sut.display(1)
        assertThat(sut.eventToMarkAsRead()).isEqualTo(LATEST)

        val sutWithUnread = createDisplayedMessages(numUnreadMessages = 1)
        events.value += message(4)
        sutWithUnread.display(1)
        assertThat(sutWithUnread.eventToMarkAsRead()).isNull()
        sutWithUnread.display(3)
        assertThat(sutWithUnread.eventToMarkAsRead()).isEqualTo(id(3))
    }

    @Test
    fun `the messages displayed are read in a room where nothing ever was`() = runTest {
        receipt = OwnReadReceipt(null, 0L)
        val sut = createDisplayedMessages()
        sut.display(1)
        assertThat(sut.eventToMarkAsRead()).isEqualTo(id(1))
    }

    @Test
    fun `nothing is read when nothing was displayed`() = runTest {
        assertThat(createDisplayedMessages().eventToMarkAsRead()).isNull()
        // The timeline isn't loaded
        assertThat(createDisplayedMessages(timelineItems = MutableSharedFlow()).eventToMarkAsRead()).isNull()
        assertThat(createDisplayedMessages(timelineItems = MutableSharedFlow(), numUnreadMessages = 0).eventToMarkAsRead()).isEqualTo(LATEST)
    }

    /** Displays the messages up to this one, at the bottom of the screen. */
    private fun DisplayedMessages.display(number: Int) {
        val belowMessages = TimelineItem.Virtual(UniqueId("virtual"), TimelineItemReadMarkerModel)
        val items = listOf(belowMessages) + events.value.asReversed().map { aTimelineItemEvent(eventId = it.eventId!!) }
        val index = items.indexOfFirst { it.isEvent(id(number)) }
        onDisplayed(firstVisibleIndex = if (index == 1) 0 else index, timelineItems = items)
    }

    private fun TestScope.createDisplayedMessages(
        timelineItems: Flow<List<MatrixTimelineItem>> = events,
        numUnreadMessages: Long = 2,
    ) = DisplayedMessages(
        room = FakeJoinedRoom(
            baseRoom = FakeBaseRoom(
                initialRoomInfo = aRoomInfo(numUnreadMessages = numUnreadMessages),
                loadOwnReadReceiptResult = { Result.success(receipt) },
            ),
            liveTimeline = FakeTimeline(timelineItems = timelineItems, getLatestEventIdResult = { Result.success(LATEST) }),
            roomCoroutineScope = backgroundScope,
        ),
    )

    private fun id(number: Int) = EventId("\$message$number")

    private fun message(number: Int, isOwn: Boolean = false) = event(number, aMessageContent(), isOwn)

    private fun event(number: Int, content: EventContent, isOwn: Boolean = false) = MatrixTimelineItem.Event(
        uniqueId = UniqueId("$number"),
        event = anEventTimelineItem(eventId = id(number), content = content, isOwn = isOwn, timestamp = number.toLong()),
    )
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.fixtures.aMessageEvent
import io.element.android.features.messages.impl.timeline.aGroupedEvents
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EVENT_ID_2
import org.junit.Test

class NewMessagesLineTest {
    // From the newest one to the oldest one
    private val newest = aMessageEvent(eventId = AN_EVENT_ID)
    private val middle = aMessageEvent(eventId = AN_EVENT_ID_2)
    private val oldest = aMessageEvent(eventId = EventId("\$oldest"))
    private val elementLine = TimelineItem.Virtual(UniqueId("read-marker"), TimelineItemReadMarkerModel)

    @Test
    fun `the line replaces the one of Element, right above the message`() {
        val items = listOf(newest, elementLine, middle, oldest).withNewMessagesLineAbove(AN_EVENT_ID_2)
        assertThat(items.eventIdsOrLine()).containsExactly(newest.eventId, middle.eventId, LINE, oldest.eventId).inOrder()
    }

    @Test
    fun `the line goes above the oldest message`() {
        val items = listOf(newest, middle).withNewMessagesLineAbove(AN_EVENT_ID_2)
        assertThat(items.eventIdsOrLine()).containsExactly(newest.eventId, middle.eventId, LINE).inOrder()
    }

    @Test
    fun `nothing changes without a message, or when it isn't loaded`() {
        val items = listOf(newest, elementLine, middle)
        assertThat(items.withNewMessagesLineAbove(null)).isSameInstanceAs(items)
        assertThat(items.withNewMessagesLineAbove(EventId("\$unknown"))).isSameInstanceAs(items)
    }

    @Test
    fun `the line goes above the group of the message`() {
        val group = aGroupedEvents()
        val items = listOf(newest, group, oldest).withNewMessagesLineAbove(group.events.last().eventId)
        assertThat(items[1]).isEqualTo(group)
        assertThat((items[2] as TimelineItem.Virtual).model).isEqualTo(TimelineItemReadMarkerModel)
        assertThat(items).hasSize(4)
    }

    @Test
    fun `the line splits the messages of a same sender`() {
        val items = listOf(
            newest.copy(groupPosition = TimelineItemGroupPosition.Last),
            middle.copy(groupPosition = TimelineItemGroupPosition.Middle),
            oldest.copy(groupPosition = TimelineItemGroupPosition.First),
        ).withNewMessagesLineAbove(AN_EVENT_ID_2)
        assertThat(items.filterIsInstance<TimelineItem.Event>().map { it.groupPosition }).containsExactly(
            TimelineItemGroupPosition.Last,
            TimelineItemGroupPosition.First,
            TimelineItemGroupPosition.None,
        ).inOrder()
    }

    private fun List<TimelineItem>.eventIdsOrLine(): List<Any?> = map { (it as? TimelineItem.Event)?.eventId ?: LINE }

    private companion object {
        const val LINE = "line"
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemReadMarkerModel
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId

private val lineId = UniqueId("leveragers_unread_from")

/**
 * Leveragers: moves the new messages line right above [eventId]. Without this message, the items are left as they are.
 *
 * The items are ordered from the newest one to the oldest one, so "above" is the next index.
 */
internal fun List<TimelineItem>.withNewMessagesLineAbove(eventId: EventId?): List<TimelineItem> {
    if (eventId == null || none { it.contains(eventId) }) return this
    val items = filterNot { it is TimelineItem.Virtual && it.model is TimelineItemReadMarkerModel }.toMutableList()
    val index = items.indexOfFirst { it.contains(eventId) }
    // The line splits a group of messages of the same sender, whose name is then displayed again below the line.
    items[index] = items[index].withGroupPosition { it.startingGroup() }
    items.getOrNull(index + 1)?.let { above -> items[index + 1] = above.withGroupPosition { it.endingGroup() } }
    items.add(index + 1, TimelineItem.Virtual(lineId, TimelineItemReadMarkerModel))
    return items
}

private fun TimelineItemGroupPosition.startingGroup() = when (this) {
    TimelineItemGroupPosition.Middle -> TimelineItemGroupPosition.First
    TimelineItemGroupPosition.Last -> TimelineItemGroupPosition.None
    TimelineItemGroupPosition.First,
    TimelineItemGroupPosition.None -> this
}

private fun TimelineItemGroupPosition.endingGroup() = when (this) {
    TimelineItemGroupPosition.Middle -> TimelineItemGroupPosition.Last
    TimelineItemGroupPosition.First -> TimelineItemGroupPosition.None
    TimelineItemGroupPosition.Last,
    TimelineItemGroupPosition.None -> this
}

private fun TimelineItem.withGroupPosition(transform: (TimelineItemGroupPosition) -> TimelineItemGroupPosition): TimelineItem {
    return if (this is TimelineItem.Event) copy(groupPosition = transform(groupPosition)) else this
}

private fun TimelineItem.contains(eventId: EventId): Boolean = when (this) {
    is TimelineItem.Event -> isEvent(eventId)
    is TimelineItem.GroupedEvents -> events.any { it.isEvent(eventId) }
    is TimelineItem.Virtual -> false
}

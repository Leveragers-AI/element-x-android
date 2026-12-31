/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.CallNotifyContent
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.FailedToParseMessageLikeContent
import io.element.android.libraries.matrix.api.timeline.item.event.FailedToParseStateContent
import io.element.android.libraries.matrix.api.timeline.item.event.LegacyCallInviteContent
import io.element.android.libraries.matrix.api.timeline.item.event.LiveLocationContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.OtherMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.PollContent
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileChangeContent
import io.element.android.libraries.matrix.api.timeline.item.event.RedactedContent
import io.element.android.libraries.matrix.api.timeline.item.event.RoomMembershipContent
import io.element.android.libraries.matrix.api.timeline.item.event.StateContent
import io.element.android.libraries.matrix.api.timeline.item.event.StickerContent
import io.element.android.libraries.matrix.api.timeline.item.event.UnableToDecryptContent
import io.element.android.libraries.matrix.api.timeline.item.event.UnknownContent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/**
 * Leveragers: what was displayed in the main timeline during one visit of a room, so that leaving it doesn't mark as read a message which never was.
 */
@SingleIn(RoomScope::class)
@Inject
class DisplayedMessages(
    private val room: JoinedRoom,
) {
    @Volatile private var newestEventId: EventId? = null

    /**
     * @param firstVisibleIndex the lowest item on screen.
     * @param timelineItems the live timeline, newest item first.
     */
    fun onDisplayed(firstVisibleIndex: Int, timelineItems: List<TimelineItem>) {
        val previousIndex = timelineItems.indexOfFirst { it.isEvent(newestEventId) }
        val newerItems = if (previousIndex == -1) timelineItems else timelineItems.take(previousIndex)
        newerItems.drop(firstVisibleIndex)
            .firstNotNullOfOrNull { (it as? TimelineItem.Event)?.eventId }
            ?.let { newestEventId = it }
    }

    /**
     * The event up to which the room can be marked as read when leaving it. It is the latest one, even if it isn't shown in the timeline (somebody
     * joining the room), unless a message was never displayed: then it is the newest event displayed.
     *
     * Null when the room is already marked as read at least that far, or when it can't be known.
     */
    suspend fun eventToMarkAsRead(): EventId? {
        val events = withTimeoutOrNull(TIMELINE_TIMEOUT) { room.liveTimeline.timelineItems.first() }
            .orEmpty()
            .filterIsInstance<MatrixTimelineItem.Event>()
        val receipt = room.loadOwnReadReceipt().getOrNull()
        val displayedIndex = events.indexOfEvent(newestEventId)
        // -1 when it is on an older event than the ones loaded, or on one which isn't shown
        val receiptIndex = events.indexOfEvent(receipt?.eventId)
        val readIndex = maxOf(displayedIndex, receiptIndex)
        val firstUnread = events.drop(readIndex + 1).firstOrNull { it.event.isMessageFromSomeoneElse() }
        val isAllRead = if (readIndex != -1 && firstUnread == null) {
            true
        } else {
            receiptIndex == -1 && room.roomInfoFlow.value.numUnreadMessages == 0L
        }
        return when {
            isAllRead -> room.liveTimeline.getLatestEventId().getOrElse {
                Timber.w(it, "Failed to get latest event id to mark as fully read")
                null
            }
            displayedIndex < receiptIndex -> null
            // The receipt can't be compared by position: what was displayed may be older, a message found by a search for instance
            receiptIndex == -1 && (receipt == null || receipt.eventId != null && isReadAt(firstUnread, receipt.timestamp)) -> null
            else -> newestEventId
        }
    }

    private fun isReadAt(message: MatrixTimelineItem.Event?, timestamp: Long): Boolean = message != null && message.event.timestamp <= timestamp

    private fun List<MatrixTimelineItem.Event>.indexOfEvent(eventId: EventId?): Int =
        if (eventId == null) -1 else indexOfLast { it.eventId == eventId }

    private fun EventTimelineItem.isMessageFromSomeoneElse(): Boolean = !isOwn && when (val content = content) {
        is MessageContent -> (content.type as? OtherMessageType)?.isKeyVerificationRequest != true
        is LiveLocationContent,
        is PollContent,
        is StickerContent,
        is UnableToDecryptContent -> true
        is CallNotifyContent,
        is FailedToParseMessageLikeContent,
        is FailedToParseStateContent,
        LegacyCallInviteContent,
        is ProfileChangeContent,
        is RedactedContent,
        is RoomMembershipContent,
        is StateContent,
        UnknownContent -> false
    }

    private companion object {
        /** The room can be left before its timeline is loaded. */
        val TIMELINE_TIMEOUT = 1.seconds
    }
}

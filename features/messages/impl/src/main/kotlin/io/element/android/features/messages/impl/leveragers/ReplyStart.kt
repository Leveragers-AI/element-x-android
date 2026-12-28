/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemLegacyCallInviteContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRtcNotificationContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemStateContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemUnknownContent
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.OwnReadReceipt
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Leveragers: the message a reply is read from. A reply taller than the screen stops there instead of scrolling to its end.
 * The rules are the same as on Element Web (`replyStart.ts`) and in the iOS app (`ReplyStart.swift`).
 */
data class ReplyStart(
    val id: UniqueId,
    val senderId: UserId,
    val lastPartMillis: Long,
) {
    /** A message somebody wrote, as opposed to a reaction, a removed message or a room change. */
    data class Message(
        val id: UniqueId,
        val eventId: EventId?,
        val senderId: UserId,
        val isMine: Boolean,
        val sentMillis: Long,
    )

    companion object {
        /** Messages one sender posts this close together are one reply (a long answer cut in parts, a file after a text). */
        private val SAME_REPLY_INTERVAL = 15.seconds.inWholeMilliseconds

        /** On opening a room, unread messages closer than this to each other are read from the first one. */
        private val SAME_EXCHANGE_INTERVAL = 10.minutes.inWholeMilliseconds

        /** The start to keep once a [message] arrives at the bottom of the timeline. */
        fun next(held: ReplyStart?, message: Message): ReplyStart? = when {
            message.isMine -> null
            held != null && held.senderId == message.senderId && message.sentMillis - held.lastPartMillis <= SAME_REPLY_INTERVAL ->
                held.copy(lastPartMillis = message.sentMillis)
            else -> ReplyStart(message.id, message.senderId, message.sentMillis)
        }

        /**
         * The start of what's left to read, going up from the newest message.
         *
         * @param messages the messages of the timeline, oldest first.
         * @param receipt what was read already, if known.
         * @param sinceMillis when the user stopped looking at the room. They missed everything since, otherwise only the latest exchange is considered.
         */
        fun unread(messages: List<Message>, receipt: OwnReadReceipt?, sinceMillis: Long? = null): ReplyStart? {
            val isReceiptLoaded = receipt?.eventId != null && messages.any { it.eventId == receipt.eventId }
            var start: Message? = null
            for (message in messages.asReversed()) {
                val isRead = when {
                    receipt == null -> false
                    isReceiptLoaded -> message.eventId == receipt.eventId
                    else -> message.sentMillis <= receipt.timestamp
                }
                val isTooOld = when {
                    sinceMillis != null -> message.sentMillis < sinceMillis
                    else -> start != null && start.sentMillis - message.sentMillis > SAME_EXCHANGE_INTERVAL
                }
                if (message.isMine || isRead || isTooOld) break
                start = message
            }
            return start?.let { ReplyStart(it.id, it.senderId, messages.last().sentMillis) }
        }
    }
}

/** The messages of the timeline, oldest first (the timeline has the newest item first). */
internal fun List<TimelineItem>.toReplyMessages(): List<ReplyStart.Message> = asReversed().mapNotNull { item ->
    (item as? TimelineItem.Event)?.takeIf { it.isMessage() }?.let { event ->
        ReplyStart.Message(
            id = event.id,
            eventId = event.eventId,
            senderId = event.senderId,
            isMine = event.isMine,
            sentMillis = event.sentTimeMillis,
        )
    }
}

private fun TimelineItem.Event.isMessage(): Boolean = when (content) {
    is TimelineItemStateContent,
    is TimelineItemRtcNotificationContent,
    TimelineItemLegacyCallInviteContent,
    TimelineItemRedactedContent,
    TimelineItemUnknownContent -> false
    else -> true
}

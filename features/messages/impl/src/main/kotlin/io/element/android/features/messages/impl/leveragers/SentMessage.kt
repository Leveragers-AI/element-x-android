/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.SendQueueUpdate
import io.element.android.libraries.matrix.api.timeline.MatrixTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.EventOrTransactionId
import io.element.android.libraries.matrix.api.timeline.item.event.toEventOrTransactionId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.runningFold

/**
 * Leveragers: waits for the user to send a message in the room, whatever its kind and the screen it's sent from.
 *
 * Everything goes through the send queue, reactions, votes, edits and deletions included, but only a message gets an item of its
 * own in the timeline: the others change the item of another message.
 */
internal suspend fun JoinedRoom.awaitSentMessage() {
    val sentEvents = subscribeToSendQueueUpdates().runningFold(emptySet<EventOrTransactionId>()) { sentEvents, update ->
        when {
            update is SendQueueUpdate.NewLocalEvent -> sentEvents + update.transactionId.toEventOrTransactionId()
            // Once the message is sent, its item only has the event id.
            update is SendQueueUpdate.SentEvent && update.transactionId.toEventOrTransactionId() in sentEvents ->
                sentEvents + update.eventId.toEventOrTransactionId()
            else -> sentEvents
        }
    }
    combine(sentEvents, liveTimeline.timelineItems) { events, items ->
        items.any { it is MatrixTimelineItem.Event && EventOrTransactionId.from(it.eventId, it.transactionId) in events }
    }.first { isMessageSent -> isMessageSent }
}

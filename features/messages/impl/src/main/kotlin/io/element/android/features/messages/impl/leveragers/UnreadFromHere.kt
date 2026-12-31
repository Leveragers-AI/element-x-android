/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.di.annotations.RoomCoroutineScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/**
 * Leveragers: "Mark as unread from here", for one visit of a room. It is shared by all the screens of the room and
 * forgotten when the room is left, so coming back from another screen (room details, media, thread) changes nothing.
 *
 * The SDK clears the unread mark along with each read receipt. So once the user has marked the room, no receipt is sent
 * until the room is left, or the user writes in it.
 */
@SingleIn(RoomScope::class)
@Inject
class UnreadFromHere(
    private val room: JoinedRoom,
    private val store: UnreadFromStore,
    @RoomCoroutineScope private val roomCoroutineScope: CoroutineScope,
) {
    private val _firstUnreadEventId = MutableStateFlow<EventId?>(null)

    /** The message the new messages line is drawn above. */
    val firstUnreadEventId: StateFlow<EventId?> = _firstUnreadEventId.asStateFlow()

    /** The mark on the homeserver must stay: nothing which clears it may be sent. */
    @Volatile private var keepsMark = false

    /** The user marked the room, or marked it as read: what was read when opening the room doesn't matter anymore. */
    @Volatile private var isOpeningOutdated = false

    @Volatile private var hasOpenedOnEvent = false

    /** The message the room was marked as unread from, read once per visit, and only if the room is marked as unread. */
    private val opening: Deferred<EventId?> by lazy {
        if (room.roomInfoFlow.value.isMarkedUnread) {
            roomCoroutineScope.async { readFirstUnreadEvent() }
        } else {
            CompletableDeferred(value = null)
        }
    }

    init {
        roomCoroutineScope.launch {
            _firstUnreadEventId.collectLatest { eventId ->
                if (eventId != null) {
                    room.awaitSentMessage()
                    onMessageSent()
                }
            }
        }
    }

    private suspend fun readFirstUnreadEvent(): EventId? {
        // On its own, as a blocking request would hold the timeout back.
        val reading = roomCoroutineScope.async {
            // A message which can't be loaded can't be opened either.
            store.read(room.roomId)?.takeIf { room.threadRootIdForEvent(it).isSuccess }
        }
        val eventId = withTimeoutOrNull(OPENING_TIMEOUT) { reading.await() }
        reading.cancel()
        Timber.d("Room ${room.roomId} is marked as unread from $eventId")
        if (eventId == null || isOpeningOutdated) return null
        _firstUnreadEventId.value = eventId
        return eventId
    }

    /** Clears the unread mark of the room when it's opened, once the message it was marked from has been read. */
    suspend fun clearMark() {
        opening.await()
        if (!keepsMark) {
            room.setUnreadFlag(isUnread = false)
        }
    }

    /**
     * The message to open the room on, given only once.
     * @param requestedEventId the message of the link or notification which opened the room, which wins.
     */
    suspend fun eventToOpen(requestedEventId: EventId?): EventId? {
        val eventId = opening.await()
        if (requestedEventId != null || isOpeningOutdated || hasOpenedOnEvent) return null
        hasOpenedOnEvent = true
        return eventId
    }

    /** The user asked for another message meanwhile (a search result), which wins. */
    fun skipEventToOpen() {
        hasOpenedOnEvent = true
    }

    /** Marks the room as unread from this message, which becomes the first unread one. */
    suspend fun mark(eventId: EventId): Result<Unit> {
        // Set before the request, so that no receipt clears the mark once it's there.
        val keptMark = keepsMark
        keepsMark = true
        return store.write(room.roomId, eventId)
            .onSuccess {
                isOpeningOutdated = true
                _firstUnreadEventId.value = eventId
            }
            .onFailure { keepsMark = keptMark }
    }

    /** The user marked the room as read. */
    fun forget() {
        keepsMark = false
        isOpeningOutdated = true
        _firstUnreadEventId.value = null
    }

    /** The user wrote in the room, so they are done with the mark. */
    private fun onMessageSent() {
        val isMarked = keepsMark
        forget()
        if (isMarked) {
            roomCoroutineScope.launch { store.clear(room.roomId) }
        }
    }

    /**
     * Whether a read receipt can be sent for what is displayed. Waits for the end of the reading when the room is opened:
     * if the room then moves to another message, what was displayed before doesn't count.
     */
    suspend fun canSendReceipt(): Boolean {
        val isHeld = !opening.isCompleted
        val eventId = opening.await()
        return !keepsMark && !(isHeld && eventId != null)
    }

    /** The room is being left. Returns whether it can be marked as read: not if its mark was set, or not read yet. */
    fun leave(): Boolean {
        if (!opening.isCompleted) {
            keepsMark = true
        }
        return !keepsMark
    }

    private companion object {
        val OPENING_TIMEOUT = 5.seconds
    }
}

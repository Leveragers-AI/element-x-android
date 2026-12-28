/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.WorkingAgentsService
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/** Everything runs in the scope of the session, on the main thread. */
@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultWorkingAgentsService(
    private val client: MatrixClient,
    private val link: RoomTypingLink,
    private val switch: StepLineSwitch,
) : WorkingAgentsService {
    private val mutableNames = MutableStateFlow<Map<RoomId, String>>(emptyMap())
    private val summaries = MutableStateFlow<Map<RoomId, RoomSummary>>(emptyMap())
    private val followedRooms = mutableMapOf<RoomId, Job>()
    private var starting: Job? = null

    override fun names(): StateFlow<Map<RoomId, String>> {
        if (starting == null) {
            starting = client.sessionCoroutineScope.launch { followRooms() }
        }
        return mutableNames.asStateFlow()
    }

    /** The rooms the person joined, and those only, once the steps of the agents are on for them. */
    private suspend fun followRooms(): Unit = coroutineScope {
        launch {
            client.roomListService.allRooms.summaries.collect { rooms ->
                summaries.value = rooms.filter { it.info.currentUserMembership == CurrentUserMembership.JOINED }.associateBy { it.roomId }
            }
        }
        summaries.collect { rooms ->
            val mainAgent = if (rooms.isEmpty()) null else switch.mainAgent()
            val roomIds = if (mainAgent == null) emptySet() else rooms.keys
            (followedRooms.keys - roomIds).forEach { followedRooms.remove(it)?.cancel() }
            if (mainAgent != null) {
                (roomIds - followedRooms.keys).forEach { followedRooms[it] = launch { followRoom(it, mainAgent) } }
            }
        }
    }

    private suspend fun followRoom(roomId: RoomId, mainAgent: UserId): Unit = coroutineScope {
        var workingAgent: UserId? = null
        var showing: Job? = null
        link.typingMembers(roomId).collect { typingMembers ->
            val agentId = typingMembers
                .firstOrNull { StepLineAccounts.areAgentsOfOnePerson(it, mainAgent) && !StepLineAccounts.holdsOldMessages(it) }
                ?.takeIf { summaries.value[roomId]?.info?.isEncrypted == true }
            // The signal is repeated for as long as the agent works.
            if (agentId == null || agentId != workingAgent || showing?.isActive != true) {
                showing?.cancel()
                showing = agentId?.let { launch { show(it, roomId) } }
            }
            workingAgent = agentId
        }
    }

    /** Until cancelled, or until the end of the typing signal must have been missed. */
    private suspend fun show(agentId: UserId, roomId: RoomId) {
        try {
            withTimeoutOrNull(StepLineContract.TYPING_INTERVAL) {
                waits(agentId, roomId).collectLatest { wait ->
                    mutableNames.update { it - roomId }
                    delay(wait)
                    val name = client.getRoom(roomId)?.use { it.userDisplayName(agentId).getOrNull() } ?: agentId.value
                    mutableNames.update { it + (roomId to name) }
                }
            }
        } finally {
            mutableNames.update { it - roomId }
        }
    }

    /** How long before the agent shows: when it starts, then each time it writes. */
    private fun waits(agentId: UserId, roomId: RoomId): Flow<Duration> = flow {
        emit(StepLineContract.LIST_INTERVAL)
        var lastTimestamp = summaries.value[roomId]?.latestEventTimestamp
        summaries.collect { rooms ->
            val room = rooms[roomId] ?: return@collect
            val timestamp = room.latestEventTimestamp
            val isNew = timestamp != null && lastTimestamp.let { it == null || timestamp > it }
            lastTimestamp = timestamp
            if (isNew && (room.latestEvent as? LatestEventValue.Remote)?.senderId == agentId) emit(StepLineContract.BACK_INTERVAL)
        }
    }
}

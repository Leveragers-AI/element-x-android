/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.appconfig.LeveragersConfig
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.AgentOffer
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.matrix.api.leveragers.RoomAgentService
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultRoomAgentService(
    private val client: MatrixClient,
    private val server: RoomAgentServer,
) : RoomAgentService {
    /** The requests of the rooms created here or already read. */
    private val requests = MutableStateFlow<Map<RoomId, RoomAgentRequest>>(emptyMap())

    /** The rooms whose space event was read, so that it's read once. */
    private val readRooms = ConcurrentHashMap.newKeySet<RoomId>()
    private val createdRooms = ConcurrentHashMap.newKeySet<RoomId>()
    private val askingRooms = MutableStateFlow<Set<RoomId>>(emptySet())

    override suspend fun getOffer(spaceId: RoomId): AgentOffer? {
        if (!LeveragersConfig.OFFERS_AGENT_CHOICE) return null
        // In the session's scope, as a request doesn't stop before its own timeout, longer than the time given here.
        val event = client.sessionCoroutineScope.async { runCatchingExceptions { server.getStateEvent(spaceId, RoomAgentFormat.AGENTS_EVENT_TYPE, "") } }
        val members = client.sessionCoroutineScope.async { runCatchingExceptions { server.getJoinedMembers(spaceId) } }
        val eventJson = withTimeoutOrNull(READING_TIMEOUT) { event.await() }
            ?.onFailure { Timber.w(it, "Could not read the agents of space $spaceId") }
            ?.getOrNull()
        val offerWithoutPictures = eventJson?.let { RoomAgentFormat.parseOffer(it, client.sessionId) }
        if (offerWithoutPictures == null) {
            members.cancel()
            return null
        }
        // Without the pictures, the agents show their initial.
        val avatarUrls = withTimeoutOrNull(PICTURES_TIMEOUT) { members.await() }?.getOrNull()?.let(RoomAgentFormat::parseAvatarUrls)
        return if (avatarUrls.isNullOrEmpty()) offerWithoutPictures else RoomAgentFormat.parseOffer(eventJson, client.sessionId, avatarUrls)
    }

    override suspend fun addRoomToSpace(spaceId: RoomId, roomId: RoomId, offer: AgentOffer, choice: AgentChoice): Result<Unit> = runCatchingExceptions {
        val serverName = client.userIdServerName()
        if (roomId !in createdRooms) {
            // The server sends an agent in as soon as it sees this event: the choice must be in the first one.
            server.putStateEvent(spaceId, RoomAgentFormat.SPACE_CHILD_EVENT_TYPE, roomId.value, RoomAgentFormat.spaceChildContent(serverName, choice))
            remember(roomId, spaceId, offer, choice)
            createdRooms.add(roomId)
        }
        server.putStateEvent(roomId, RoomAgentFormat.SPACE_PARENT_EVENT_TYPE, spaceId.value, RoomAgentFormat.spaceParentContent(serverName))
    }

    override fun isCreatedWithChoice(roomId: RoomId): Boolean = roomId in createdRooms

    override fun forget(roomId: RoomId) {
        createdRooms.remove(roomId)
        requests.update { it - roomId }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun roomAgent(room: BaseRoom, isBeginningShown: Flow<Boolean>): Flow<RoomAgent?> {
        if (!LeveragersConfig.OFFERS_AGENT_CHOICE) return flowOf(null)
        val roomId = room.roomId
        val statuses = flow {
            if (requests.value[roomId] == null) {
                emit(null)
                // No request for most rooms: only one nobody else is in, or whose beginning is to say who answers.
                combine(room.roomInfoFlow, isBeginningShown) { info, isShown -> !info.isDm && (isShown || info.joinedMembersCount <= 1) }.first { it }
                read(roomId)
            }
            val membersCount = room.roomInfoFlow.map { listOf(it.joinedMembersCount, it.activeMembersCount) }.distinctUntilChanged()
            emitAll(
                combine(requests.map { it[roomId] }.distinctUntilChanged(), membersCount) { request, _ -> request }
                    .transformLatest { request -> if (request == null) emit(null) else follow(room, request) }
            )
        }
        return combine(statuses, askingRooms) { agent, asking -> agent?.copy(isAsking = roomId in asking) }.distinctUntilChanged()
    }

    override suspend fun askForAgent(roomId: RoomId, choice: AgentChoice): Result<Unit> {
        askingRooms.update { it + roomId }
        return runCatchingExceptions {
            val request = requests.value[roomId] ?: error("No agent was asked for in room $roomId")
            val event = server.getStateEvent(request.spaceId, RoomAgentFormat.SPACE_CHILD_EVENT_TYPE, roomId.value)
            val content = event?.let { RoomAgentFormat.askAgainContent(it, choice, at = server.now()) } ?: error("Room $roomId is not in its space")
            server.putStateEvent(request.spaceId, RoomAgentFormat.SPACE_CHILD_EVENT_TYPE, roomId.value, content)
            remember(roomId, request.spaceId, request.offer, choice)
        }
            .onFailure { Timber.e(it, "Could not ask for the agent of room $roomId again") }
            .also { askingRooms.update { it - roomId } }
    }

    private fun remember(roomId: RoomId, spaceId: RoomId, offer: AgentOffer, choice: AgentChoice) {
        requests.update { it + (roomId to RoomAgentRequest(spaceId, offer, choice, sentAt = server.now(), knownSince = server.elapsed())) }
    }

    /** Reads what was asked for in a room this device doesn't know about. A failure leaves an ordinary room, read again when it's next opened. */
    private suspend fun read(roomId: RoomId) {
        if (roomId in readRooms) return
        runCatchingExceptions {
            val found = client.spaceService.joinedParents(roomId).getOrThrow().firstNotNullOfOrNull { space ->
                server.getStateEvent(space.roomId, RoomAgentFormat.SPACE_CHILD_EVENT_TYPE, roomId.value)
                    ?.let { RoomAgentFormat.parseChoice(it, client.sessionId) }
                    ?.let { space.roomId to it }
            }
            if (found != null) {
                val (spaceId, read) = found
                val offer = getOffer(spaceId) ?: return
                requests.update { known ->
                    // Unless it was asked for again meanwhile.
                    if (roomId in known) known else known + (roomId to RoomAgentRequest(spaceId, offer, read.choice, read.sentAt, server.elapsed()))
                }
            }
            readRooms.add(roomId)
        }.onFailure { Timber.w(it, "Could not read the agent of room $roomId") }
    }

    private suspend fun FlowCollector<RoomAgent?>.follow(room: BaseRoom, request: RoomAgentRequest) {
        fun status(members: Map<UserId, RoomMembershipState>) = RoomAgentRule.status(request, members, client.sessionId, server.now(), server.elapsed())
        // The members take a moment to load: a room just created has none to wait for.
        if (room.roomId in createdRooms && room.info().joinedMembersCount <= 1) emit(status(emptyMap())?.roomAgent)
        val members = room.getMembers(MAXIMUM_MEMBERS)
            .onFailure { Timber.w(it, "Could not read the members of room ${room.roomId}") }
            .getOrNull()
            ?.associate { it.userId to it.membership }
        while (true) {
            val status = members?.let(::status)
            emit(status?.roomAgent)
            delay(status?.changesIn ?: break)
        }
    }

    private companion object {
        val READING_TIMEOUT = 5.seconds
        val PICTURES_TIMEOUT = 2.seconds
        const val MAXIMUM_MEMBERS = 1_000
    }
}

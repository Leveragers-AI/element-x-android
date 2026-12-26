/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.leveragers

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.BaseRoom
import kotlinx.coroutines.flow.Flow

/**
 * Leveragers: choosing the agent of a new room, then following its arrival. The formats are those of Element Web and of
 * the iOS app, see LEVERAGERS.md.
 */
interface RoomAgentService {
    /**
     * Reads the agents our server lists in the space for the person.
     *
     * @param spaceId the space the room is to be created in.
     * @return the agents, or `null` when there is no valid list or it can't be read soon enough.
     */
    suspend fun getOffer(spaceId: RoomId): AgentOffer?

    /**
     * Adds a new room to its space along with the choice, instead of `SpaceService.addChildToSpace`, which would send the main agent.
     * After a failure, calling it again only sends what is missing.
     *
     * @param spaceId the space the room goes in.
     * @param roomId the new room.
     * @param offer the list the choice was made from.
     * @param choice who is to answer in the room.
     */
    suspend fun addRoomToSpace(spaceId: RoomId, roomId: RoomId, offer: AgentOffer, choice: AgentChoice): Result<Unit>

    /** Whether the room was added to its space with a choice, on this device and since the app started. */
    fun isCreatedWithChoice(roomId: RoomId): Boolean

    /** Forgets a room that couldn't be added to its space. */
    fun forget(roomId: RoomId)

    /**
     * Follows the agent of a room; `null` for an ordinary room, and whenever there is a doubt.
     *
     * @param room the opened room.
     * @param isBeginningShown whether the beginning of the room is loaded: it says who answers.
     */
    fun roomAgent(room: BaseRoom, isBeginningShown: Flow<Boolean>): Flow<RoomAgent?>

    /**
     * Asks again for an agent, or for another one, in a room already in its space.
     *
     * @param roomId the room the agent is missing from.
     * @param choice who is to answer in the room.
     */
    suspend fun askForAgent(roomId: RoomId, choice: AgentChoice): Result<Unit>
}

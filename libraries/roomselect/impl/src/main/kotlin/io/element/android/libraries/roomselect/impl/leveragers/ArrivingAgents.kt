/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.roomselect.impl.leveragers

import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.RoomInfo
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Leveragers: among these rooms, those whose composer is closed until their agent is there, with its name.
 *
 * Only the rooms nobody else has joined are looked into: once somebody has, the composer is open. For most people that is
 * none, and the service asks the homeserver once at most about each of the others.
 */
internal fun Flow<List<RoomInfo>>.arrivingAgents(client: MatrixClient): Flow<ImmutableMap<RoomId, String>> = channelFlow {
    val arrivingAgents = MutableStateFlow(persistentMapOf<RoomId, String>())
    launch { arrivingAgents.collect(::send) }
    // Followed until the end, as searching changes the list all the time.
    val followedRooms = mutableSetOf<RoomId>()
    collect { rooms ->
        rooms
            .filter { !it.isDm && it.joinedMembersCount <= 1 && followedRooms.add(it.id) }
            .forEach { info ->
                launch {
                    client.getRoom(info.id)?.use { room ->
                        client.roomAgentService.roomAgent(room, isBeginningShown = flowOf(false)).collect { roomAgent ->
                            arrivingAgents.update {
                                if (roomAgent?.isComposerClosed == true) it.putting(info.id, roomAgent.agent.label) else it.removing(info.id)
                            }
                        }
                    }
                }
            }
    }
}

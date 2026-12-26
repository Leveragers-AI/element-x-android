/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.leveragers

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.AgentOffer
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.matrix.api.leveragers.RoomAgentService
import io.element.android.libraries.matrix.api.leveragers.SpaceAgent
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.tests.testutils.lambda.lambdaError
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeRoomAgentService(
    private val getOfferResult: (RoomId) -> AgentOffer? = { null },
    private val addRoomToSpaceResult: (RoomId, RoomId, AgentChoice) -> Result<Unit> = { _, _, _ -> lambdaError() },
    private val askForAgentResult: (RoomId, AgentChoice) -> Result<Unit> = { _, _ -> lambdaError() },
    private val forgetResult: (RoomId) -> Unit = { lambdaError() },
    private val createdRoomIds: Set<RoomId> = emptySet(),
) : RoomAgentService {
    val roomAgentFlow = MutableStateFlow<RoomAgent?>(null)

    override suspend fun getOffer(spaceId: RoomId): AgentOffer? = getOfferResult(spaceId)

    override suspend fun addRoomToSpace(spaceId: RoomId, roomId: RoomId, offer: AgentOffer, choice: AgentChoice): Result<Unit> =
        addRoomToSpaceResult(spaceId, roomId, choice)

    override fun isCreatedWithChoice(roomId: RoomId): Boolean = roomId in createdRoomIds

    override fun forget(roomId: RoomId) = forgetResult(roomId)

    override fun roomAgent(room: BaseRoom, isBeginningShown: Flow<Boolean>): Flow<RoomAgent?> = roomAgentFlow

    override suspend fun askForAgent(roomId: RoomId, choice: AgentChoice): Result<Unit> = askForAgentResult(roomId, choice)
}

fun anAgent(
    name: String = "hibiki",
    label: String = "Hibiki",
    isMain: Boolean = false,
    description: String? = null,
) = SpaceAgent(name = name, label = label, userId = UserId("@camille.$name:example.org"), isMain = isMain, description = description)

fun aMainAgent() = anAgent(name = "main", label = "Nagomi", isMain = true)

fun anAgentOffer(
    others: List<SpaceAgent> = listOf(anAgent()),
    canCreate: Boolean = true,
) = aMainAgent().let { main -> AgentOffer(main = main, agents = (listOf(main) + others).toImmutableList(), canCreate = canCreate) }

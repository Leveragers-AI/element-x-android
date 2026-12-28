/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.leveragers.StepLineService
import io.element.android.libraries.matrix.api.leveragers.StepLines
import io.element.android.libraries.matrix.api.room.BaseRoom
import io.element.android.libraries.matrix.api.room.joinedRoomMembers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

@SingleIn(SessionScope::class)
@ContributesBinding(SessionScope::class)
class DefaultStepLineService(
    private val client: MatrixClient,
    private val link: StepLineLink,
    private val processLifecycleOwner: LifecycleOwner,
    server: RoomAgentServer,
) : StepLineService {
    private val switch = StepLineSwitch(client.sessionId, server) {
        // Right after the app has started, the spaces take a moment to load.
        withTimeoutOrNull(SPACES_TIMEOUT) { client.spaceService.topLevelSpacesFlow.first { it.isNotEmpty() } }.orEmpty().map { it.roomId }
    }

    private val rooms = mutableMapOf<RoomId, RoomStepLines>()

    override fun stepLines(room: BaseRoom): StepLines {
        val stepLines = rooms.getOrPut(room.roomId) {
            RoomStepLines(
                roomId = room.roomId,
                me = client.sessionId,
                link = link,
                scope = client.sessionCoroutineScope,
                isInForeground = processLifecycleOwner.lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) },
                mainAgent = switch::mainAgent,
            )
        }
        // Nothing is followed in a room that isn't encrypted: no member, no agent.
        stepLines.observeMembers(
            combine(room.membersStateFlow, room.roomInfoFlow.map { it.isEncrypted == true }.distinctUntilChanged()) { members, isEncrypted ->
                if (isEncrypted) members.joinedRoomMembers().mapTo(mutableSetOf()) { it.userId } else emptySet()
            }
        )
        return stepLines
    }

    private companion object {
        val SPACES_TIMEOUT = 10.seconds
    }
}

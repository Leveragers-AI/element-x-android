/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.AgentOffer
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.matrix.api.room.RoomMembershipState

/**
 * What the person asked for in a room.
 */
internal data class RoomAgentRequest(
    val spaceId: RoomId,
    val offer: AgentOffer,
    val choice: AgentChoice,
    /** When, in the server's time (the phone's for a room created here). */
    val sentAt: Long,
    /** When this device learnt it, in milliseconds since the phone started: its date may be wrong, this isn't. */
    val knownSince: Long,
)

/** Where the agent is, and in how many milliseconds that changes by itself. */
internal data class RoomAgentStatus(val roomAgent: RoomAgent, val changesIn: Long? = null)

/** Leveragers: the arrival rule, the same as Element Web's `readRoomAgent`. */
internal object RoomAgentRule {
    /** Past this, an agent that hasn't joined is said to be missing. */
    const val MISSING_AFTER_MILLIS = 30_000L

    /** Past this, the room is an ordinary one again: nobody stays in front of a closed composer. */
    const val FORGOTTEN_AFTER_MILLIS = 600_000L

    /**
     * Where the agent is, `null` for an ordinary room. The members hold every known membership of the room, past ones included.
     */
    fun status(
        request: RoomAgentRequest,
        members: Map<UserId, RoomMembershipState>,
        me: UserId,
        now: Long,
        elapsed: Long,
    ): RoomAgentStatus? {
        val offer = request.offer
        val isNew = request.choice is AgentChoice.New
        val wanted = when (val choice = request.choice) {
            is AgentChoice.New -> offer.main
            is AgentChoice.Existing -> offer.agents.firstOrNull { it.name == choice.name }
        }

        // While a room changes hands both agents are in it: the one asked for, or the one that was just created.
        val joined = offer.agents.filter { members[it.userId] == RoomMembershipState.JOIN }
        val present = joined.firstOrNull { !isNew && it == wanted } ?: joined.firstOrNull { !it.isMain } ?: joined.firstOrNull()
        if (present != null) {
            return RoomAgentStatus(RoomAgent(RoomAgent.Status.Here, present, isCreating = isNew && present.isMain, main = offer.main))
        }

        // Somebody else is there or was there: whatever happened since, this is no longer an arrival.
        if (wanted == null || members.any { (userId, membership) -> userId != me && membership != RoomMembershipState.INVITE }) return null

        // The older of the two ages is the right one, as the date of the phone may be wrong.
        val age = maxOf(0, now - request.sentAt, elapsed - request.knownSince)
        val (status, end) = when {
            age < MISSING_AFTER_MILLIS -> RoomAgent.Status.Arriving to MISSING_AFTER_MILLIS
            age < FORGOTTEN_AFTER_MILLIS -> RoomAgent.Status.Missing to FORGOTTEN_AFTER_MILLIS
            else -> return null
        }
        return RoomAgentStatus(RoomAgent(status, wanted, isCreating = isNew, main = offer.main), changesIn = end - age)
    }
}

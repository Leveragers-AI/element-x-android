/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.leveragers

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.collections.immutable.ImmutableList

/**
 * Leveragers: an agent of the person, from the list our server publishes in their space. The label is the name shown; the
 * name is what the server calls the agent, sent back with the choice.
 */
data class SpaceAgent(
    val name: String,
    val label: String,
    val userId: UserId,
    val isMain: Boolean,
    val description: String? = null,
    val avatarUrl: String? = null,
)

/**
 * Leveragers: who can answer in a new room.
 *
 * @property main the person's main agent, also the first of [agents].
 * @property agents the main agent, then the others in alphabetical order.
 * @property canCreate whether a room can be opened to create a new agent.
 */
@Immutable
data class AgentOffer(
    val main: SpaceAgent,
    val agents: ImmutableList<SpaceAgent>,
    val canCreate: Boolean,
)

/** Leveragers: who the person asked for in a room. */
@Immutable
sealed interface AgentChoice {
    /** An agent of the list, by its [SpaceAgent.name]. */
    data class Existing(val name: String) : AgentChoice

    /** A new agent, created with the main one. [isUnnamed]: the room is to take the name of the new agent. */
    data class New(val isUnnamed: Boolean = false) : AgentChoice
}

/**
 * Leveragers: where the agent of a room is.
 */
@Immutable
data class RoomAgent(
    val status: Status,
    /** The one that is there, else the one expected. */
    val agent: SpaceAgent,
    /** Whether the main agent comes, or is there, to create a new agent. */
    val isCreating: Boolean,
    val main: SpaceAgent,
    /** Whether a new request is being sent. */
    val isAsking: Boolean = false,
) {
    enum class Status { Arriving, Missing, Here }

    /** What is written before the agent is in the encrypted room would never reach it. */
    val isComposerClosed: Boolean = status != Status.Here

    /** The same request again. */
    val retryChoice: AgentChoice = if (isCreating) AgentChoice.New() else AgentChoice.Existing(agent.name)
}

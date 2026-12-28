/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.createroom.impl.configureroom

import androidx.compose.foundation.text.input.TextFieldState
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.AgentOffer
import io.element.android.libraries.matrix.api.leveragers.SpaceAgent
import java.text.Normalizer

/** From this many agents, a search field comes above the list. */
private const val SEARCH_FROM = 7
private val diacriticsRegex = Regex("\\p{M}+")

/**
 * Leveragers: which agent answers in the new room.
 */
data class AgentChoiceState(
    val offer: AgentOffer,
    val choice: AgentChoice,
    val search: TextFieldState,
) {
    val isNewAgent: Boolean = choice is AgentChoice.New

    /** There is nothing to choose: at most, a link to create another agent. */
    val isSingleAgent: Boolean = offer.agents.size == 1

    val showsSearch: Boolean = offer.agents.size >= SEARCH_FROM

    fun isChosen(agent: SpaceAgent): Boolean = (choice as? AgentChoice.Existing)?.name == agent.name

    /** The agents whose name or description holds the text searched, whatever its case and accents, in the order of the list. */
    fun matchingAgents(): List<SpaceAgent> {
        val wanted = search.text.toString().trim().folded()
        return offer.agents.filter { "${it.label} ${it.description.orEmpty()}".folded().contains(wanted) }
    }

    /** The choice sent: the room of a new agent left without a name takes the agent's. */
    fun choiceFor(roomName: String?): AgentChoice = if (isNewAgent) AgentChoice.New(isUnnamed = roomName.isNullOrBlank()) else choice
}

/** The main agent is chosen to start with. */
internal fun defaultAgentChoiceState(offer: AgentOffer) = AgentChoiceState(
    offer = offer,
    choice = AgentChoice.Existing(offer.main.name),
    search = TextFieldState(),
)

private fun String.folded(): String = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(diacriticsRegex, "")

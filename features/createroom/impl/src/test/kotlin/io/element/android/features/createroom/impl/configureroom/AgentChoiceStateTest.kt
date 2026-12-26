/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.createroom.impl.configureroom

import androidx.compose.foundation.text.input.TextFieldState
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.test.leveragers.anAgent
import io.element.android.libraries.matrix.test.leveragers.anAgentOffer
import org.junit.Test

class AgentChoiceStateTest {
    @Test
    fun `the search comes from 7 agents`() {
        assertThat(defaultAgentChoiceState(anAgentOffer(others = List(5) { anAgent(name = "a$it") })).showsSearch).isFalse()
        assertThat(defaultAgentChoiceState(anAgentOffer(others = List(6) { anAgent(name = "a$it") })).showsSearch).isTrue()
    }

    @Test
    fun `the search ignores case and accents, and looks in the descriptions, in the order of the list`() {
        val others = listOf(anAgent("a", "Écriture"), anAgent("b", "Finance", description = "Réécrit les factures"), anAgent("c", "Veille"))
        fun search(text: String) = defaultAgentChoiceState(anAgentOffer(others = others)).copy(search = TextFieldState(text)).matchingAgents().map { it.label }
        assertThat(search(" ECRI ")).containsExactly("Écriture", "Finance").inOrder()
        assertThat(search("véille")).containsExactly("Veille")
        assertThat(search("")).containsExactly("Nagomi", "Écriture", "Finance", "Veille").inOrder()
        assertThat(search("zzz")).isEmpty()
    }

    @Test
    fun `only the room of a new agent can be unnamed`() {
        val state = defaultAgentChoiceState(anAgentOffer())
        assertThat(state.choiceFor("")).isEqualTo(AgentChoice.Existing("main"))
        assertThat(state.copy(choice = AgentChoice.New()).choiceFor(" ")).isEqualTo(AgentChoice.New(isUnnamed = true))
        assertThat(state.copy(choice = AgentChoice.New()).choiceFor("A")).isEqualTo(AgentChoice.New(isUnnamed = false))
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.createroom.impl.configureroom

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.test.leveragers.anAgent
import io.element.android.libraries.matrix.test.leveragers.anAgentOffer
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test

class AgentChoiceViewTest : RobolectricTest() {
    @Test
    fun `the agents are a single choice, the new one last`() = runAndroidComposeUiTest<ComponentActivity> {
        val chosen = mutableListOf<AgentChoice>()
        setSafeContent {
            AgentChoiceView(defaultAgentChoiceState(anAgentOffer()), canCreateRoom = true, onChoose = { chosen.add(it) }, onCreateNewAgentClick = {})
        }
        onAllNodes(isSelectable()).assertCountEquals(3)
        onNodeWithText("Nagomi").assertIsSelected()
        onNodeWithText("Hibiki").assertIsNotSelected().performClick()
        onNodeWithText("Create a new agent").performClick()
        assertThat(chosen).containsExactly(AgentChoice.Existing("hibiki"), AgentChoice.New()).inOrder()
    }

    @Test
    fun `creating an agent isn't offered when the server doesn't allow it`() = runAndroidComposeUiTest<ComponentActivity> {
        setSafeContent {
            AgentChoiceView(defaultAgentChoiceState(anAgentOffer(canCreate = false)), canCreateRoom = true, onChoose = {}, onCreateNewAgentClick = {})
        }
        onAllNodes(isSelectable()).assertCountEquals(2)
        onNodeWithText("Create a new agent").assertDoesNotExist()
    }

    @Test
    fun `with a single agent, only a link creates another one`() = runAndroidComposeUiTest<ComponentActivity> {
        var clicks = 0
        setSafeContent {
            AgentChoiceView(
                defaultAgentChoiceState(anAgentOffer(others = emptyList())),
                canCreateRoom = true,
                onChoose = {},
                onCreateNewAgentClick = { clicks++ }
            )
        }
        onAllNodes(isSelectable()).assertCountEquals(0)
        onNodeWithText("Create a new agent instead").performClick()
        assertThat(clicks).isEqualTo(1)
    }

    @Test
    fun `with a single agent and no other to create, nothing shows`() = runAndroidComposeUiTest<ComponentActivity> {
        setSafeContent {
            AgentChoiceView(
                defaultAgentChoiceState(anAgentOffer(others = emptyList(), canCreate = false)),
                canCreateRoom = true,
                onChoose = {},
                onCreateNewAgentClick = {},
            )
        }
        onNodeWithText("Create a new agent instead").assertDoesNotExist()
    }

    @Test
    fun `a search keeps the chosen agent and the new one, and Enter chooses nothing`() = runAndroidComposeUiTest<ComponentActivity> {
        val others = List(6) { anAgent(name = "a$it", label = "Agent $it") }
        val state = defaultAgentChoiceState(anAgentOffer(others = others))
        val chosen = mutableListOf<AgentChoice>()
        setSafeContent {
            AgentChoiceView(state, canCreateRoom = true, onChoose = { chosen.add(it) }, onCreateNewAgentClick = {})
        }
        state.search.edit { append("agent 3") }
        waitForIdle()
        onAllNodes(isSelectable()).assertCountEquals(3)
        onNodeWithText("Agent 3").assertIsNotSelected()
        onNodeWithText("Nagomi").assertIsSelected()
        state.search.edit { append("zzz") }
        waitForIdle()
        onNodeWithText("No agent with that name.").assertExists()
        onAllNodes(isSelectable()).assertCountEquals(2)
        onNode(hasSetTextAction()).performImeAction()
        assertThat(chosen).isEmpty()
    }
}

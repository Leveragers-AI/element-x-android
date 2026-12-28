/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.leveragers

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.matrix.test.leveragers.aMainAgent
import io.element.android.libraries.matrix.test.leveragers.anAgent
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test

class RoomAgentBeginningViewTest : RobolectricTest() {
    private val missing = RoomAgent(RoomAgent.Status.Missing, anAgent(), isCreating = false, main = aMainAgent())

    @Test
    fun `a missing agent can be asked for again, or the main one instead`() = runAndroidComposeUiTest<ComponentActivity> {
        val asked = mutableListOf<AgentChoice>()
        setSafeContent { RoomAgentBeginningView(roomName = "A room", roomAgent = missing, onAskForAgent = { asked.add(it) }) }
        onNodeWithText("Hibiki couldn't join this room").assertExists()
        onNodeWithText("Retry").performClick()
        onNodeWithText("Continue with Nagomi").performClick()
        assertThat(asked).containsExactly(AgentChoice.Existing("hibiki"), AgentChoice.Existing("main")).inOrder()
    }

    @Test
    fun `a missing main agent can only be asked for again, once at a time`() = runAndroidComposeUiTest<ComponentActivity> {
        setSafeContent {
            RoomAgentBeginningView(roomName = "A room", roomAgent = missing.copy(agent = aMainAgent(), isAsking = true), onAskForAgent = {})
        }
        onNodeWithText("Retry").assertIsNotEnabled()
        onNodeWithText("Continue with Nagomi").assertDoesNotExist()
    }

    @Test
    fun `the beginning of the room says who answers`() = runAndroidComposeUiTest<ComponentActivity> {
        setSafeContent { RoomAgentBeginningView(roomName = "A room", roomAgent = missing.copy(status = RoomAgent.Status.Here), onAskForAgent = {}) }
        onNodeWithText("A room").assertExists()
        onNodeWithText("Hibiki answers you in this room.").assertExists()
    }
}

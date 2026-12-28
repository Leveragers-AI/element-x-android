/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.leveragers

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.ComposeLocalTimelineEventRendererConfig
import io.element.android.features.messages.impl.timeline.ProvideTimelineEventRendererConfig
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.ATimelineItemEventRow
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemTextContent
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import io.element.android.libraries.testtags.TestTag
import io.element.android.libraries.testtags.TestTags
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val A_LINE = "Reading the quote"

// The real sizes of the texts, on the screen of a phone.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class AgentStepViewTest : RobolectricTest() {
    private var isMessage by mutableStateOf(true)
    private var step by mutableStateOf(anAgentStepState(line = A_LINE))

    @Test
    fun `the sentence is where the message of the agent will come, in a room and with the agent only`() = runAndroidComposeUiTest<ComponentActivity> {
        setRow(isDm = false)
        assertSamePlace()
    }

    @Test
    fun `the sentence is where the message of the agent will come, in a direct message`() = runAndroidComposeUiTest<ComponentActivity> {
        setRow(isDm = true)
        assertSamePlace()
    }

    @Test
    fun `the sentence joins the last message of the agent as its next one does`() = runAndroidComposeUiTest<ComponentActivity> {
        step = anAgentStepState(line = A_LINE, joinsLastMessage = true)
        setRow(isDm = false)
        assertSamePlace()
    }

    @Test
    fun `the dots alone have the height of the sentence to come, and a longer sentence keeps its room`() = runAndroidComposeUiTest<ComponentActivity> {
        isMessage = false
        step = anAgentStepState(line = null)
        setRow(isDm = false)
        val dots = bounds(TestTags.agentStep)
        onNodeWithContentDescription("Hibiki is typing", substring = true).assertExists()
        step = anAgentStepState(line = A_LINE)
        waitForIdle()
        val sentence = bounds(TestTags.agentStep)
        assertThat(sentence.top).isEqualTo(dots.top)
        assertThat(sentence.height).isEqualTo(dots.height)
        assertThat(sentence.width).isGreaterThan(dots.width)

        step = anAgentStepState(line = "$A_LINE, then the one of last year, then the one of the other supplier", workingMinutes = 2)
        waitForIdle()
        val tall = bounds(TestTags.agentStep)
        assertThat(tall.height).isGreaterThan(dots.height)
        // The time it has taken is not read each minute.
        onNodeWithContentDescription("2 min", substring = true).assertDoesNotExist()
        step = anAgentStepState(line = A_LINE)
        waitForIdle()
        assertThat(bounds(TestTags.agentStep).height).isEqualTo(tall.height)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setRow(isDm: Boolean) = setContent {
        val roomInfo = aTimelineRoomInfo(isDm = isDm)
        // The renderer the app uses by default, and not `setSafeContent`, which places the time of a message below its text.
        ProvideTimelineEventRendererConfig(
            ComposeLocalTimelineEventRendererConfig(isComposeRendererEnabled = true, currentUserId = null, fontScale = 1f)
        ) {
            Column {
                if (isMessage) {
                    ATimelineItemEventRow(
                        event = aTimelineItemEvent(
                            senderId = step.agentId,
                            senderDisplayName = "Hibiki",
                            content = aTimelineItemTextContent(body = A_LINE).copy(
                                messageTree = DocumentNode(persistentListOf(ParagraphNode(AnnotatedString(A_LINE), persistentMapOf()))),
                            ),
                            groupPosition = if (step.joinsLastMessage) TimelineItemGroupPosition.Last else TimelineItemGroupPosition.None,
                        ),
                        timelineRoomInfo = roomInfo,
                    )
                } else {
                    AgentStepView(state = step, timelineRoomInfo = roomInfo)
                }
            }
        }
    }

    private fun AndroidComposeUiTest<ComponentActivity>.bounds(tag: TestTag): DpRect = onNodeWithTag(tag.value, useUnmergedTree = true).getBoundsInRoot()

    private fun AndroidComposeUiTest<ComponentActivity>.assertSamePlace() {
        val message = bounds(TestTags.messageBubble)
        isMessage = false
        waitForIdle()
        val sentence = bounds(TestTags.agentStep)
        assertThat(sentence.left).isEqualTo(message.left)
        assertThat(sentence.top).isEqualTo(message.top)
        assertThat(sentence.bottom).isEqualTo(message.bottom)
    }
}

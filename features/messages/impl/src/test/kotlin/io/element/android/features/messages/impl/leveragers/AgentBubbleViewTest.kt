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
import androidx.compose.ui.test.assertHasNoClickAction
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
class AgentBubbleViewTest : RobolectricTest() {
    private var isMessage by mutableStateOf(true)
    private var bubble by mutableStateOf(anAgentBubbleState(line = A_LINE))

    @Test
    fun `the bubble is where the message of the agent will come, in a room and with the agent only`() = runAndroidComposeUiTest<ComponentActivity> {
        setRow(isDm = false)
        assertSamePlace()
    }

    @Test
    fun `the bubble is where the message of the agent will come, in a direct message`() = runAndroidComposeUiTest<ComponentActivity> {
        setRow(isDm = true)
        assertSamePlace()
    }

    @Test
    fun `the bubble joins the last message of the agent as its next one does`() = runAndroidComposeUiTest<ComponentActivity> {
        bubble = anAgentBubbleState(line = A_LINE, joinsLastMessage = true)
        setRow(isDm = false)
        assertSamePlace()
    }

    @Test
    fun `the dots alone have the height of the sentence to come, and a longer sentence keeps its room`() = runAndroidComposeUiTest<ComponentActivity> {
        isMessage = false
        bubble = anAgentBubbleState(line = null)
        setRow(isDm = false)
        val dots = bubbleBounds()
        val dotsRow = onNodeWithContentDescription("Hibiki is typing", substring = true).getBoundsInRoot()
        bubble = anAgentBubbleState(line = A_LINE)
        waitForIdle()
        val sentence = bubbleBounds()
        assertThat(sentence.top).isEqualTo(dots.top)
        assertThat(sentence.height).isEqualTo(dots.height)
        assertThat(sentence.width).isGreaterThan(dots.width)

        bubble = anAgentBubbleState(line = "$A_LINE, then the one of last year, then the one of the other supplier")
        waitForIdle()
        val tallRow = onNodeWithContentDescription("$A_LINE, then", substring = true).getBoundsInRoot()
        assertThat(tallRow.height).isGreaterThan(dotsRow.height)
        bubble = anAgentBubbleState(line = A_LINE)
        waitForIdle()
        assertThat(onNodeWithContentDescription(A_LINE).getBoundsInRoot().height).isEqualTo(tallRow.height)
        assertThat(bubbleBounds().height).isEqualTo(dots.height)
    }

    @Test
    fun `it is not a message, there is nothing to tap`() = runAndroidComposeUiTest<ComponentActivity> {
        isMessage = false
        setRow(isDm = false)
        onNodeWithTag(TestTags.messageBubble.value, useUnmergedTree = true).assertHasNoClickAction()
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
                            senderId = bubble.agentId,
                            senderDisplayName = "Hibiki",
                            content = aTimelineItemTextContent(body = A_LINE).copy(
                                messageTree = DocumentNode(persistentListOf(ParagraphNode(AnnotatedString(A_LINE), persistentMapOf()))),
                            ),
                            groupPosition = if (bubble.joinsLastMessage) TimelineItemGroupPosition.Last else TimelineItemGroupPosition.None,
                        ),
                        timelineRoomInfo = roomInfo,
                    )
                } else {
                    AgentBubbleView(state = bubble, timelineRoomInfo = roomInfo)
                }
            }
        }
    }

    private fun AndroidComposeUiTest<ComponentActivity>.bubbleBounds(): DpRect =
        onNodeWithTag(TestTags.messageBubble.value, useUnmergedTree = true).getBoundsInRoot()

    private fun AndroidComposeUiTest<ComponentActivity>.assertSamePlace() {
        val message = bubbleBounds()
        isMessage = false
        waitForIdle()
        val sentence = bubbleBounds()
        assertThat(sentence.left).isEqualTo(message.left)
        assertThat(sentence.top).isEqualTo(message.top)
        assertThat(sentence.bottom).isEqualTo(message.bottom)
    }
}

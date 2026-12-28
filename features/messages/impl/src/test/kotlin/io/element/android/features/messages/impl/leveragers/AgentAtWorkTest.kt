/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemStateEventContent
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemTypingNotificationModel
import io.element.android.features.messages.impl.typing.TypingNotificationState
import io.element.android.features.messages.impl.typing.aTypingNotificationState
import io.element.android.features.messages.impl.typing.aTypingRoomMember
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomMembersState
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.leveragers.FakeStepLineService
import io.element.android.libraries.matrix.test.leveragers.FakeStepLines
import io.element.android.libraries.matrix.test.leveragers.aStepLineState
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

private const val NOW = 1_000_000_000L

class AgentAtWorkTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val agentId = UserId("@camille.coach:example.org")
    private val typingAgent = aTypingNotificationState(typingMembers = listOf(aTypingRoomMember("Coach")), reserveSpace = true)
    private val stepLines = FakeStepLines()
    private val typingMembers = MutableStateFlow<List<UserId>>(emptyList())
    private val preferences = InMemorySessionPreferencesStore()
    private val clock = FakeSystemClock(NOW)
    private var typing = typingAgent

    @Test
    fun `nothing changes for a person whose space doesn't say so`() = runTest {
        val agentAtWork = createAgentAtWork()
        agentAtWork.onTimelineItems(listOf(aMessage()))
        agentAtWork.presenter().test {
            assertThat(awaitItem()).isSameInstanceAs(typingAgent)
            agentAtWork.onTimelineItems(listOf(aMessage(sentMillis = NOW), aMessage()))
            expectNoEvents()
        }
        assertThat(stepLines.answersCount).isEqualTo(0)
    }

    @Test
    fun `what the agent is doing takes the place of the people typing`() = runTest {
        stepLines.state.value = aStepLineState(agentId = agentId, line = "Je relis le devis")
        createAgentAtWork().presenter().test {
            val state = awaitItem()
            assertThat(state.typingMembers).isEmpty()
            assertThat(state.reserveSpace).isFalse()
            with(state.agentStep!!) {
                assertThat(line).isEqualTo("Je relis le devis")
                assertThat(agentAvatar.name).isEqualTo("Coach")
                assertThat(agentAvatar.url).isEqualTo("mxc://example.org/coach")
                assertThat(joinsLastMessage).isFalse()
            }
            // Done: it goes at once, and the others who type are shown again.
            stepLines.state.value = aStepLineState(agentId = agentId)
            assertThat(awaitItem()).isEqualTo(typingAgent.copy(reserveSpace = false))
        }
    }

    @Test
    fun `the dots alone have the place of the sentence to come, only alone with the agent`() = runTest {
        stepLines.state.value = aStepLineState(agentId = agentId, isAgentWorking = true)
        createAgentAtWork().presenter().test {
            assertThat(awaitItem()).isEqualTo(typingAgent.copy(reserveSpace = false))
            stepLines.state.value = aStepLineState(agentId = agentId, isAgentWorking = true, isWithAgentOnly = true)
            val state = awaitItem()
            assertThat(state.typingMembers).isEmpty()
            assertThat(state.agentStep!!.line).isNull()
            // No other dots once the work is over, even if the typing signal lasts.
            stepLines.state.value = aStepLineState(agentId = agentId, isWithAgentOnly = true)
            assertThat(awaitItem()).isEqualTo(aTypingNotificationState())
        }
    }

    @Test
    fun `just after the agent has written, no dots alone, and a sentence that joins its message`() = runTest {
        stepLines.state.value = aStepLineState(agentId = agentId, isAgentWorking = true, isWithAgentOnly = true, mayBeDone = true)
        val agentAtWork = createAgentAtWork()
        agentAtWork.onTimelineItems(listOf(aTypingItem(), aMessage(sentMillis = NOW - 1000)))
        agentAtWork.presenter().test {
            assertThat(awaitItem().agentStep).isNull()
            // It goes on: its dots join its message.
            stepLines.state.value = stepLines.state.value.copy(mayBeDone = false)
            with(awaitItem().agentStep!!) {
                assertThat(line).isNull()
                assertThat(joinsLastMessage).isTrue()
            }
            stepLines.state.value = stepLines.state.value.copy(line = "Je relis le devis")
            assertThat(awaitItem().agentStep!!.joinsLastMessage).isTrue()
            // Its last message is no longer recent: the next one will have the avatar.
            clock.epochMillisResult = NOW + 300_000
            stepLines.state.value = stepLines.state.value.copy(line = "Je compare les prix")
            assertThat(awaitItem().agentStep!!.joinsLastMessage).isFalse()
        }
    }

    @Test
    fun `how long the agent has been working is told with its sentence`() = runTest {
        stepLines.state.value = aStepLineState(agentId = agentId, isAgentWorking = true, isWithAgentOnly = true, workingSince = NOW - 125_000)
        createAgentAtWork().presenter().test {
            assertThat(awaitItem().agentStep!!.workingMinutes).isEqualTo(0)
            stepLines.state.value = stepLines.state.value.copy(line = "Je relis le devis")
            assertThat(consumeItemsUntilPredicate { it.agentStep?.workingMinutes == 2 }.last().agentStep!!.line).isEqualTo("Je relis le devis")
            clock.epochMillisResult = NOW + 60_000
            assertThat(consumeItemsUntilPredicate { it.agentStep?.workingMinutes == 3 }).isNotEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the message of the agent takes the place of its sentence`() = runTest {
        stepLines.state.value = aStepLineState(agentId = agentId, line = "Je relis le devis")
        val agentAtWork = createAgentAtWork()
        agentAtWork.presenter().test {
            awaitItem()
            // The first messages bring no news, nor someone else's.
            val first = aMessage(sentMillis = 1000)
            agentAtWork.onTimelineItems(listOf(first))
            agentAtWork.onTimelineItems(listOf(aMessage(sentMillis = 2000, senderId = UserId("@camille:example.org")), first))
            assertThat(stepLines.answersCount).isEqualTo(0)
            val answer = aMessage(sentMillis = 3000)
            agentAtWork.onTimelineItems(listOf(aTypingItem(), answer, first))
            assertThat(stepLines.answersCount).isEqualTo(1)
            assertThat(consumeItemsUntilPredicate { it.agentStep == null }.last().agentStep).isNull()
            // The same one again, corrected for instance.
            agentAtWork.onTimelineItems(listOf(aTypingItem(), answer, first))
            assertThat(stepLines.answersCount).isEqualTo(1)
        }
        // Off the screen, then back: what came in the meantime is not news either.
        agentAtWork.onTimelineItems(listOf(aMessage(sentMillis = 4000)))
        agentAtWork.presenter().test {
            awaitItem()
            agentAtWork.onTimelineItems(listOf(aMessage(sentMillis = 5000)))
            assertThat(stepLines.answersCount).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the room is followed while it is on screen, and the typing signal is passed on`() = runTest {
        createAgentAtWork().presenter().test {
            awaitItem()
            assertThat(stepLines.screens).hasSize(1)
            typingMembers.value = listOf(agentId)
            typingMembers.value = emptyList()
            assertThat(stepLines.workingSignals).containsExactly(true, false).inOrder()
        }
        assertThat(stepLines.screens).isEmpty()
    }

    @Test
    fun `nothing is followed in a thread, nor when the people typing are hidden`() = runTest {
        stepLines.state.value = aStepLineState(agentId = agentId, line = "Je relis le devis")
        createAgentAtWork().presenter(Timeline.Mode.Thread(A_THREAD_ID)).test {
            assertThat(awaitItem()).isSameInstanceAs(typingAgent)
        }
        preferences.setRenderTypingNotifications(false)
        typing = typingAgent.copy(renderTypingNotifications = false)
        createAgentAtWork().presenter().test {
            assertThat(awaitItem()).isSameInstanceAs(typing)
            assertThat(stepLines.screens).isEmpty()
        }
    }

    @Test
    fun `the next message joins a recent message of the agent only`() {
        val last = LastMessage.of(listOf(aTypingItem(), aMessage(sentMillis = NOW)))!!
        assertThat(last.isJoinedBy(agentId, at = NOW + 300_000)).isTrue()
        assertThat(last.isJoinedBy(agentId, at = NOW + 300_001)).isFalse()
        assertThat(last.isJoinedBy(UserId("@camille:example.org"), at = NOW)).isFalse()
        val stateEvent = aTimelineItemEvent(senderId = agentId, content = aTimelineItemStateEventContent(), sentTimeMillis = NOW)
        assertThat(LastMessage.of(listOf(stateEvent))!!.isJoinedBy(agentId, at = NOW)).isFalse()
        assertThat(LastMessage.of(listOf(aTypingItem()))).isNull()
    }

    private fun aMessage(sentMillis: Long = 0, senderId: UserId = agentId) = aTimelineItemEvent(senderId = senderId, sentTimeMillis = sentMillis)

    private fun aTypingItem() = TimelineItem.Virtual(UniqueId("typing"), TimelineItemTypingNotificationModel)

    private fun createAgentAtWork() = AgentAtWork(
        room = FakeJoinedRoom(roomTypingMembersFlow = typingMembers).apply {
            givenRoomMembersState(
                RoomMembersState.Ready(persistentListOf(aRoomMember(agentId, displayName = "Coach", avatarUrl = "mxc://example.org/coach")))
            )
        },
        stepLineService = FakeStepLineService(stepLines),
        sessionPreferencesStore = preferences,
        systemClock = clock,
    )

    private fun AgentAtWork.presenter(timelineMode: Timeline.Mode = Timeline.Mode.Live) = Presenter<TypingNotificationState> { present(typing, timelineMode) }
}

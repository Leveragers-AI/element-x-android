/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.StepLineState
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RoomStepLinesTest {
    private val me = UserId("@camille:example.org")
    private val main = UserId("@camille.main:example.org")
    private val agent = UserId("@camille.coach:example.org")
    private val someone = UserId("@morgane:example.org")

    private val link = FakeStepLineLink()
    private val members = MutableStateFlow(setOf(me, agent))
    private val isInForeground = MutableStateFlow(true)
    private var mainAgent: UserId? = main
    private val screen = Any()

    @Test
    fun `the agent is told, and its sentence shows, changes, and goes when it is done`() = runTest {
        val lines = createWatchedLines()
        assertThat(link.watches).hasSize(1)
        with(link.watches.single()) {
            assertThat(agentId).isEqualTo(agent)
            assertThat(roomId).isEqualTo(A_ROOM_ID)
            assertThat(isOn).isTrue()
            assertThat(key).hasSize(32)
        }
        assertThat(lines.state.value.agentId).isEqualTo(agent)
        say(1, "Je relis le devis")
        assertThat(lines.line).isEqualTo("Je relis le devis")
        advanceTimeBy(10.seconds)
        say(2, "Je compare les prix")
        assertThat(lines.line).isEqualTo("Je compare les prix")
        say(3)
        assertThat(lines.line).isNull()
    }

    @Test
    fun `it is told again every 30 s with the same key, another one in another room`() = runTest {
        createWatchedLines()
        advanceTimeBy(60.seconds)
        runCurrent()
        assertThat(link.told).containsExactly(true, true, true)
        assertThat(link.watches.map { it.key }.toSet()).hasSize(1)
        createWatchedLines()
        assertThat(link.watches.map { it.key }.toSet()).hasSize(2)
    }

    @Test
    fun `it is told again after a message that could not leave`() = runTest {
        link.failures = 1
        createWatchedLines()
        assertThat(link.told).isEmpty()
        advanceTimeBy(30.seconds)
        runCurrent()
        assertThat(link.told).containsExactly(true)
    }

    @Test
    fun `nobody is told when it is off, and it is followed when it changes`() = runTest {
        mainAgent = null
        val lines = createWatchedLines()
        advanceTimeBy(60.seconds)
        runCurrent()
        assertThat(link.watches).isEmpty()
        assertThat(lines.state.value.agentId).isNull()
        mainAgent = main
        advanceTimeBy(30.seconds)
        runCurrent()
        assertThat(link.told).containsExactly(true)
        mainAgent = null
        advanceTimeBy(30.seconds)
        runCurrent()
        assertThat(link.told).containsExactly(true, false).inOrder()
        assertThat(lines.state.value.agentId).isNull()
    }

    @Test
    fun `nobody is told without an agent of the person, nor with two`() = runTest {
        for (others in listOf(setOf(someone), setOf(UserId("@morgane.main:example.org")), setOf(UserId("@camille.coach:other.org")), setOf(agent, main))) {
            members.value = others + me
            createWatchedLines()
        }
        assertThat(link.watches).isEmpty()
    }

    @Test
    fun `the accounts that hold the messages brought from another app don't count`() = runTest {
        members.value = setOf(me, UserId("@camille.tg-1000000001:example.org"), agent, UserId("@camille.tg-1000000002:example.org"))
        val lines = createWatchedLines()
        assertThat(link.watches.map { it.agentId }).containsExactly(agent)
        assertThat(lines.state.value.isWithAgentOnly).isTrue()
    }

    @Test
    fun `the person is alone with the agent or not`() = runTest {
        members.value = setOf(me, agent, someone)
        val lines = createWatchedLines()
        assertThat(lines.state.value.isWithAgentOnly).isFalse()
        members.value = setOf(me, agent)
        runCurrent()
        assertThat(lines.state.value.isWithAgentOnly).isTrue()
    }

    @Test
    fun `the message of the agent takes the place of its sentence until the next step`() = runTest {
        val lines = createWatchedLines()
        say(5, "Je relis le devis")
        lines.agentHasWritten()
        assertThat(lines.line).isNull()
        // The renewal says the same sentence again.
        say(5, "Je relis le devis")
        assertThat(lines.line).isNull()
        say(6, "Je compare les prix")
        assertThat(lines.line).isEqualTo("Je compare les prix")
    }

    @Test
    fun `what is not for this room is ignored, and does not stop what follows`() = runTest {
        val lines = createWatchedLines()
        say(1) { link.say(it, "D'un autre agent", sender = main) }
        say(2) { link.say(it, "D'un autre salon", roomId = A_ROOM_ID_2) }
        say(3) { link.say(it, "Pour un autre salon", sealedFor = A_ROOM_ID_2) }
        say(4) { link.say(it, "D'une autre clé", key = ByteArray(32)) }
        assertThat(lines.line).isNull()
        say(1, "Je relis le devis")
        assertThat(lines.line).isEqualTo("Je relis le devis")
    }

    @Test
    fun `a late sentence is ignored, and a server that restarted is followed`() = runTest {
        val lines = createWatchedLines()
        say(1_798_330_000_000, "Je relis le devis")
        say(1_798_329_999_000, "J'ouvre le dossier")
        advanceTimeBy(5.seconds)
        assertThat(lines.line).isEqualTo("Je relis le devis")
        say(1_798_330_060_000)
        assertThat(lines.line).isNull()
        lines.agentHasWritten()
        say(1_798_330_090_000, "Je compare les prix")
        assertThat(lines.line).isEqualTo("Je compare les prix")
    }

    @Test
    fun `a sentence is forgotten after 90 s without being said again`() = runTest {
        val lines = createWatchedLines()
        say(1, "Je relis le devis")
        advanceTimeBy(60.seconds)
        say(1, "Je relis le devis")
        advanceTimeBy(89.seconds)
        assertThat(lines.line).isEqualTo("Je relis le devis")
        advanceTimeBy(1.seconds)
        runCurrent()
        assertThat(lines.line).isNull()
    }

    @Test
    fun `a sentence stays the time to be read, then only the latest shows`() = runTest {
        assertThat(RoomStepLines.readingTime("Je relis")).isEqualTo(2200.milliseconds)
        assertThat(RoomStepLines.readingTime("a".repeat(60))).isEqualTo(3600.milliseconds)

        val lines = createWatchedLines()
        say(1, "Je relis le devis")
        advanceTimeBy(1000)
        say(2, "J'ouvre le dossier")
        advanceTimeBy(1000)
        say(3, "Je compare les prix")
        advanceTimeBy(199)
        assertThat(lines.line).isEqualTo("Je relis le devis")
        advanceTimeBy(1)
        runCurrent()
        assertThat(lines.line).isEqualTo("Je compare les prix")
        // No sentence at all takes effect at once, with the one that was waiting.
        say(4, "J'écris le résumé")
        say(5)
        assertThat(lines.line).isNull()
        advanceTimeBy(10.seconds)
        assertThat(lines.line).isNull()
    }

    @Test
    fun `the room left is followed a moment more, and its sentence is there for who comes back`() = runTest {
        val lines = createWatchedLines()
        say(1, "Je relis le devis")
        lines.setOnScreen(screen, false)
        assertThat(lines.line).isEqualTo("Je relis le devis")
        advanceTimeBy(20.seconds)
        say(2, "Je compare les prix")
        assertThat(lines.line).isEqualTo("Je compare les prix")
        advanceTimeBy(40.seconds)
        runCurrent()
        assertThat(link.told).containsExactly(true, true, true)

        // The room opened again reads its members again.
        members.value = emptySet()
        lines.observeMembers(members)
        lines.setOnScreen(Any(), true)
        assertThat(lines.line).isEqualTo("Je compare les prix")
        runCurrent()
        members.value = setOf(me, agent)
        runCurrent()
        assertThat(lines.line).isEqualTo("Je compare les prix")
        assertThat(link.told).containsExactly(true, true, true, true)
        // Back for good: what was to stop it no longer does.
        advanceTimeBy(6.minutes)
        assertThat(link.told).doesNotContain(false)
    }

    @Test
    fun `the room left for 5 min is forgotten`() = runTest {
        val lines = createWatchedLines()
        lines.setOnScreen(screen, false)
        advanceTimeBy(299.seconds)
        say(1, "Je relis le devis", isWorking = true)
        assertThat(lines.line).isNotNull()
        advanceTimeBy(1.seconds)
        runCurrent()
        assertThat(link.told.count { !it }).isEqualTo(1)
        assertThat(link.told.last()).isFalse()
        assertThat(lines.state.value).isEqualTo(StepLineState.Unknown)
        val count = link.told.size
        advanceTimeBy(5.minutes)
        assertThat(link.told).hasSize(count)
    }

    @Test
    fun `a second screen keeps the room`() = runTest {
        val lines = createWatchedLines()
        lines.setOnScreen(Any(), true)
        lines.setOnScreen(screen, false)
        advanceTimeBy(10.minutes)
        assertThat(link.told).doesNotContain(false)
    }

    @Test
    fun `whether the agent works is kept for who comes back, 90 s at most without news`() = runTest {
        val lines = createLines()
        // The typing signal, before the agent of the room is known.
        lines.setOnScreen(screen, true)
        lines.setAgentWorking(true)
        runCurrent()
        assertThat(lines.state.value.agentId).isEqualTo(agent)
        assertThat(lines.state.value.isAgentWorking).isTrue()
        lines.setOnScreen(screen, false)
        assertThat(lines.state.value.isAgentWorking).isTrue()

        lines.setOnScreen(screen, true)
        say(1, isWorking = false)
        assertThat(lines.state.value.isAgentWorking).isFalse()
        say(1, isWorking = true)
        assertThat(lines.state.value.isAgentWorking).isTrue()
        // A sentence alone changes nothing.
        say(2, "Je relis le devis")
        assertThat(lines.state.value.isAgentWorking).isTrue()
        advanceTimeBy(91.seconds)
        assertThat(lines.state.value.isAgentWorking).isFalse()
    }

    @Test
    fun `the sentence stays while the app is away, until its lease ends`() = runTest {
        val lines = createWatchedLines()
        say(1, "Je relis le devis")
        isInForeground.value = false
        runCurrent()
        assertThat(link.told).containsExactly(true, false).inOrder()
        advanceTimeBy(60.seconds)
        assertThat(lines.line).isEqualTo("Je relis le devis")
        assertThat(link.told).hasSize(2)

        isInForeground.value = true
        runCurrent()
        assertThat(link.told).containsExactly(true, false, true).inOrder()
        assertThat(lines.line).isEqualTo("Je relis le devis")
        // The answer came in the meantime: the server says there is nothing to show.
        say(2)
        assertThat(lines.line).isNull()

        say(3, "Je compare les prix")
        isInForeground.value = false
        advanceTimeBy(91.seconds)
        assertThat(lines.line).isNull()
    }

    @Test
    fun `the dots of an agent that has written come back only later, or at once for a new job`() = runTest {
        val lines = createWatchedLines()
        lines.setAgentWorking(true)
        assertThat(lines.state.value.mayBeDone).isFalse()
        lines.agentHasWritten()
        assertThat(lines.state.value.mayBeDone).isTrue()
        // The typing signal goes on: it isn't a new job.
        advanceTimeBy(4.seconds)
        lines.setAgentWorking(true)
        assertThat(lines.state.value.mayBeDone).isTrue()
        advanceTimeBy(1.seconds)
        runCurrent()
        assertThat(lines.state.value.mayBeDone).isFalse()
        assertThat(lines.state.value.isAgentWorking).isTrue()

        lines.agentHasWritten()
        lines.setAgentWorking(false)
        assertThat(lines.state.value.mayBeDone).isTrue()
        lines.setAgentWorking(true)
        assertThat(lines.state.value.mayBeDone).isFalse()
    }

    @Test
    fun `a job counts from its start, even when the typing signal stops before its end`() = runTest {
        val lines = createWatchedLines()
        assertThat(lines.state.value.workingSince).isNull()
        advanceTimeBy(1.seconds)
        lines.setAgentWorking(true)
        assertThat(lines.state.value.workingSince).isEqualTo(1000)
        advanceTimeBy(1.seconds)
        say(1, "Je relis le devis")
        lines.setAgentWorking(false)
        lines.setAgentWorking(true)
        assertThat(lines.state.value.workingSince).isEqualTo(1000)

        advanceTimeBy(1.seconds)
        lines.agentHasWritten()
        lines.setAgentWorking(false)
        lines.setAgentWorking(true)
        assertThat(lines.state.value.workingSince).isEqualTo(3000)
    }

    @Test
    fun `a job whose sentence comes before the typing signal doesn't count from the former one`() = runTest {
        val lines = createWatchedLines()
        advanceTimeBy(1.seconds)
        lines.setAgentWorking(true)
        say(1, "Je relis le devis")
        lines.agentHasWritten()
        // Still typing: it may go on.
        assertThat(lines.state.value.workingSince).isEqualTo(1000)
        lines.setAgentWorking(false)
        assertThat(lines.state.value.workingSince).isNull()

        advanceTimeBy(1.minutes)
        say(2, "Je compare les prix")
        assertThat(lines.state.value.workingSince).isEqualTo(61_000)
        lines.setAgentWorking(true)
        assertThat(lines.state.value.workingSince).isEqualTo(61_000)
    }

    @Test
    fun `a job is over once the agent neither works nor says anything, whichever stops last`() = runTest {
        val lines = createWatchedLines()
        advanceTimeBy(1.seconds)
        // The sentence last, said to be over.
        lines.setAgentWorking(true)
        say(1, "Je relis le devis")
        lines.setAgentWorking(false)
        assertThat(lines.state.value.workingSince).isEqualTo(1000)
        say(2)
        assertThat(lines.state.value.workingSince).isNull()
        // The sentence last, without news for 90 s.
        say(3, "Je compare les prix")
        assertThat(lines.state.value.workingSince).isEqualTo(1000)
        advanceTimeBy(91.seconds)
        assertThat(lines.line).isNull()
        assertThat(lines.state.value.workingSince).isNull()
        // The typing signal last, without news for 90 s either.
        lines.setAgentWorking(true)
        assertThat(lines.state.value.workingSince).isEqualTo(92_000)
        advanceTimeBy(91.seconds)
        assertThat(lines.state.value.isAgentWorking).isFalse()
        assertThat(lines.state.value.workingSince).isNull()
    }

    @Test
    fun `a sentence without any typing signal counts from its first word`() = runTest {
        val lines = createWatchedLines()
        advanceTimeBy(2.seconds)
        say(1, "Je relis le devis")
        assertThat(lines.state.value.workingSince).isEqualTo(2000)
    }

    private val RoomStepLines.line get() = state.value.line

    private fun TestScope.say(n: Long, text: String? = null, isWorking: Boolean? = null) = say(n) { link.say(it, text, isWorking) }

    private fun TestScope.say(n: Long, send: (Long) -> Unit) {
        runCurrent()
        send(n)
        runCurrent()
    }

    private fun TestScope.createLines() = RoomStepLines(
        roomId = A_ROOM_ID,
        me = me,
        link = link,
        scope = backgroundScope,
        isInForeground = isInForeground,
        mainAgent = { mainAgent },
        now = { currentTime },
    ).also {
        it.observeMembers(members)
        runCurrent()
    }

    private fun TestScope.createWatchedLines() = createLines().also {
        it.setOnScreen(screen, true)
        runCurrent()
    }
}

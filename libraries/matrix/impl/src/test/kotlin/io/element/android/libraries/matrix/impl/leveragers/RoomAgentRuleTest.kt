/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.test.A_SPACE_ID
import io.element.android.libraries.matrix.test.leveragers.aMainAgent
import io.element.android.libraries.matrix.test.leveragers.anAgent
import io.element.android.libraries.matrix.test.leveragers.anAgentOffer
import org.junit.Test

private const val NOW = 1_800_000_000_000

class RoomAgentRuleTest {
    private val me = UserId("@camille:example.org")
    private val lea = UserId("@lea:example.org")
    private val hibiki = anAgent()
    private val main = aMainAgent()

    @Test
    fun `an agent arrives, is missing after 30 s and forgotten after 10 min`() {
        val arriving = status(age = 0)!!
        assertThat(arriving.roomAgent.status).isEqualTo(RoomAgent.Status.Arriving)
        assertThat(arriving.roomAgent.agent).isEqualTo(hibiki)
        assertThat(arriving.roomAgent.isComposerClosed).isTrue()
        assertThat(arriving.changesIn).isEqualTo(30_000)
        assertThat(status(age = 29_999)!!.roomAgent.status).isEqualTo(RoomAgent.Status.Arriving)
        val missing = status(age = 30_000)!!
        assertThat(missing.roomAgent.status).isEqualTo(RoomAgent.Status.Missing)
        assertThat(missing.roomAgent.isComposerClosed).isTrue()
        assertThat(missing.changesIn).isEqualTo(570_000)
        assertThat(status(age = 600_000)).isNull()
    }

    @Test
    fun `an agent that is there opens the composer, whenever it came`() {
        for (age in listOf(0L, 60_000L, 6_000_000L)) {
            val here = status(age = age, members = mapOf(hibiki.userId to RoomMembershipState.JOIN))!!
            assertThat(here.roomAgent.status).isEqualTo(RoomAgent.Status.Here)
            assertThat(here.roomAgent.isComposerClosed).isFalse()
            assertThat(here.changesIn).isNull()
        }
    }

    @Test
    fun `the agent that is there is named, whoever was asked for`() {
        val join = RoomMembershipState.JOIN
        assertThat(status(members = mapOf(main.userId to join))!!.roomAgent.agent).isEqualTo(main)
        assertThat(status(members = mapOf(main.userId to join, hibiki.userId to join))!!.roomAgent.agent).isEqualTo(hibiki)
        assertThat(status(AgentChoice.Existing("main"), members = mapOf(main.userId to join, hibiki.userId to join))!!.roomAgent.agent).isEqualTo(main)
    }

    @Test
    fun `the main agent comes to create a new one, then leaves the room to it`() {
        val join = RoomMembershipState.JOIN
        val arriving = status(AgentChoice.New())!!.roomAgent
        assertThat(arriving.agent).isEqualTo(main)
        assertThat(arriving.isCreating).isTrue()
        assertThat(arriving.retryChoice).isEqualTo(AgentChoice.New())
        val creating = status(AgentChoice.New(), members = mapOf(main.userId to join))!!.roomAgent
        assertThat(creating.isCreating).isTrue()
        assertThat(creating.isComposerClosed).isFalse()
        val created = status(AgentChoice.New(), members = mapOf(main.userId to join, hibiki.userId to join))!!.roomAgent
        assertThat(created.agent).isEqualTo(hibiki)
        assertThat(created.isCreating).isFalse()
    }

    @Test
    fun `a room somebody else is or was in stays open, not one they are only invited to`() {
        for (membership in RoomMembershipState.entries - RoomMembershipState.INVITE) {
            assertThat(status(members = mapOf(lea to membership))).isNull()
        }
        assertThat(status(members = mapOf(hibiki.userId to RoomMembershipState.LEAVE))).isNull()
        assertThat(status(members = mapOf(lea to RoomMembershipState.INVITE, hibiki.userId to RoomMembershipState.INVITE))).isNotNull()
    }

    @Test
    fun `an agent no longer in the list leaves the room open`() {
        assertThat(status(AgentChoice.Existing("parti"))).isNull()
    }

    @Test
    fun `a phone whose clock is wrong never keeps the composer closed for longer`() {
        // Ahead by an hour: the room is an ordinary one at once.
        assertThat(status(age = 3_600_000, knownFor = 0)).isNull()
        // Behind by an hour: the time since this device knows of the request counts.
        assertThat(status(age = -3_600_000, knownFor = 0)!!.changesIn).isEqualTo(30_000)
        assertThat(status(age = -3_600_000, knownFor = 30_000)!!.roomAgent.status).isEqualTo(RoomAgent.Status.Missing)
        assertThat(status(age = -3_600_000, knownFor = 600_000)).isNull()
    }

    private fun status(
        choice: AgentChoice = AgentChoice.Existing("hibiki"),
        age: Long = 0,
        knownFor: Long = age.coerceAtLeast(0),
        members: Map<UserId, RoomMembershipState> = emptyMap(),
    ) = RoomAgentRule.status(
        request = RoomAgentRequest(A_SPACE_ID, anAgentOffer(), choice, sentAt = NOW - age, knownSince = 5_000),
        members = members + (me to RoomMembershipState.JOIN),
        me = me,
        now = NOW,
        elapsed = 5_000 + knownFor,
    )
}

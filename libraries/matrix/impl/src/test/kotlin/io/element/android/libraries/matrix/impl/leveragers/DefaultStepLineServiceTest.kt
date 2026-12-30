/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import androidx.lifecycle.Lifecycle
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomMembersState
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.spaces.SpaceService
import io.element.android.libraries.matrix.test.A_SPACE_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.previewutils.room.aSpaceRoom
import io.element.android.tests.testutils.FakeLifecycleOwner
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ON = """{"v":1,"users":["@camille:example.org"],"steps":true}"""

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultStepLineServiceTest {
    private val me = UserId("@camille:example.org")
    private val agent = UserId("@camille.coach:example.org")
    private val link = FakeStepLineLink()
    private val spaceService = object : SpaceService by FakeSpaceService() {
        override val topLevelSpacesFlow = MutableStateFlow(listOf(aSpaceRoom(roomId = A_SPACE_ID)))
    }
    private val lifecycleOwner = FakeLifecycleOwner(initialState = Lifecycle.State.RESUMED)
    private var readsCount = 0
    private var features: () -> String? = { event(ON) }

    @Test
    fun `the agent of an encrypted room is told when the main agent says so in the space`() = runTest {
        open(createService())
        assertThat(link.watches.map { it.agentId to it.isOn }).containsExactly(agent to true)
    }

    @Test
    fun `nobody is told, whatever the reason it is off`() = runTest {
        val off = listOf(
            null,
            "",
            event("""{"v":1,"users":["$me"]}"""),
            event("""{"v":1,"users":["$me"],"steps":false}"""),
            event("""{"v":1,"users":["$me"],"steps":"true"}"""),
            event("""{"v":2,"users":["$me"],"steps":true}"""),
            event("""{"v":1,"users":["@other:example.org"],"steps":true}"""),
            // Written by the person, by another of her agents, by the agent of a colleague, by one of another server.
            event(ON, sender = "$me"),
            event(ON, sender = "$agent"),
            event(ON, sender = "@morgane.main:example.org"),
            event(ON, sender = "@camille.main:other.org"),
        )
        for (answer in off) {
            features = { answer }
            open(createService())
        }
        advanceTimeBy(1.minutes)
        assertThat(readsCount).isEqualTo(off.size)
        assertThat(link.watches).isEmpty()
    }

    @Test
    fun `nobody is told in a room that isn't encrypted, nor when the agent has left it`() = runTest {
        open(createService(), aRoom(isEncrypted = false))
        open(createService(), aRoom(agentMembership = RoomMembershipState.LEAVE))
        advanceTimeBy(1.minutes)
        assertThat(link.watches).isEmpty()
    }

    @Test
    fun `the space is read again every 5 min, and what it said stands when it can't be read`() = runTest {
        open(createService())
        advanceTimeBy(299.seconds)
        assertThat(readsCount).isEqualTo(1)
        features = { throw IOException() }
        advanceTimeBy(1.minutes)
        assertThat(readsCount).isGreaterThan(1)
        assertThat(link.told).doesNotContain(false)
        features = { event("""{"v":1,"users":["$me"],"steps":false}""") }
        advanceTimeBy(1.minutes)
        assertThat(link.told.last()).isFalse()
    }

    @Test
    fun `the same room is found again, and the app is followed when it leaves the screen`() = runTest {
        val service = createService()
        open(service)
        assertThat(service.stepLines(aRoom())).isSameInstanceAs(service.stepLines(aRoom()))
        lifecycleOwner.givenState(Lifecycle.State.CREATED)
        runCurrent()
        assertThat(link.told).containsExactly(true, false).inOrder()
    }

    private fun event(content: String, sender: String = "@camille.main:example.org") = """{"sender":"$sender","content":$content}"""

    private fun aRoom(isEncrypted: Boolean = true, agentMembership: RoomMembershipState = RoomMembershipState.JOIN) = FakeBaseRoom(
        sessionId = me,
        initialRoomInfo = aRoomInfo(isEncrypted = isEncrypted),
    ).apply {
        givenRoomMembersState(RoomMembersState.Ready(persistentListOf(aRoomMember(me), aRoomMember(agent, membership = agentMembership))))
    }

    private fun TestScope.open(service: DefaultStepLineService, room: FakeBaseRoom = aRoom()) {
        service.stepLines(room).setOnScreen(this, true)
        runCurrent()
    }

    private fun TestScope.createService(): DefaultStepLineService {
        val client = FakeMatrixClient(sessionId = me, sessionCoroutineScope = backgroundScope, spaceService = spaceService)
        return DefaultStepLineService(
            client = client,
            link = link,
            processLifecycleOwner = lifecycleOwner,
            switch = StepLineSwitch(client, createServer()),
        )
    }

    private fun TestScope.createServer() = object : RoomAgentServer {
        override suspend fun getStateEvent(roomId: RoomId, type: String, stateKey: String): String? {
            assertThat(listOf(roomId.value, type, stateKey)).containsExactly(A_SPACE_ID.value, "com.leveragers.features", "").inOrder()
            readsCount++
            return features()
        }

        override suspend fun getEvent(roomId: RoomId, eventId: EventId): String = error("Not to be read")

        override suspend fun getJoinedMembers(roomId: RoomId): String = error("Not to be read")

        override suspend fun putStateEvent(roomId: RoomId, type: String, stateKey: String, content: String) = error("Not to be written")

        override fun now(): Long = currentTime

        override fun elapsed(): Long = currentTime
    }
}

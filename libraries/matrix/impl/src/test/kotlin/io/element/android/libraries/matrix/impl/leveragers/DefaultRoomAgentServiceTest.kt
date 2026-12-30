/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.matrix.api.room.RoomMember
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SPACE_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.leveragers.anAgentOffer
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.previewutils.room.aSpaceRoom
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

private const val A_CHILD_EVENT =
    """{"sender":"@camille:example.org","origin_server_ts":1000000,"content":{"via":["example.org"],"com.leveragers.agent":{"v":1,"name":"hibiki"}}}"""

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultRoomAgentServiceTest : RobolectricTest() {
    private val me = UserId("@camille:example.org")
    private val hibiki = UserId("@camille.hibiki:example.org")

    @Test
    fun `the offer is read with the pictures`() = runTest {
        val server = FakeRoomAgentServer(this, members = { """{"joined":{"$hibiki":{"avatar_url":"mxc://example.org/a"}}}""" })
        val offer = createService(server).getOffer(A_SPACE_ID)!!
        assertThat(offer.agents.map { it.label }).containsExactly("Nagomi", "Hibiki").inOrder()
        assertThat(offer.agents[1].avatarUrl).isEqualTo("mxc://example.org/a")
    }

    @Test
    fun `the offer goes without the pictures when they fail or are late`() = runTest {
        assertThat(createService(FakeRoomAgentServer(this, members = { throw IOException() })).getOffer(A_SPACE_ID)).isNotNull()
        assertThat(createService(FakeRoomAgentServer(this, members = { awaitCancellation() })).getOffer(A_SPACE_ID)).isNotNull()
        testScheduler.advanceUntilIdle()
        coroutineContext.cancelChildren()
    }

    @Test
    fun `there is no offer without a list, on a failure, nor past 5 s`() = runTest {
        assertThat(createService(FakeRoomAgentServer(this, agents = { null })).getOffer(A_SPACE_ID)).isNull()
        assertThat(createService(FakeRoomAgentServer(this, agents = { throw IOException() })).getOffer(A_SPACE_ID)).isNull()
        val start = currentTime
        val late = FakeRoomAgentServer(this, agents = {
            delay(20_000)
            anOfferEvent()
        })
        assertThat(createService(late).getOffer(A_SPACE_ID)).isNull()
        assertThat(currentTime - start).isEqualTo(5_000)
    }

    @Test
    fun `the choice goes in the first event, then the parent, and only what failed is sent again`() = runTest {
        val server = FakeRoomAgentServer(this)
        val service = createService(server)
        val choice = AgentChoice.Existing("hibiki")
        server.failures = 1
        assertThat(service.addRoomToSpace(A_SPACE_ID, A_ROOM_ID, anAgentOffer(), choice).isFailure).isTrue()
        assertThat(service.isCreatedWithChoice(A_ROOM_ID)).isFalse()
        server.failingType = "m.space.parent"
        server.failures = 1
        assertThat(service.addRoomToSpace(A_SPACE_ID, A_ROOM_ID, anAgentOffer(), choice).isFailure).isTrue()
        assertThat(service.addRoomToSpace(A_SPACE_ID, A_ROOM_ID, anAgentOffer(), choice).isSuccess).isTrue()
        assertThat(service.isCreatedWithChoice(A_ROOM_ID)).isTrue()
        assertThat(server.written).containsExactly(
            "$A_SPACE_ID m.space.child $A_ROOM_ID " + """{"via":["example.org"],"suggested":false,"com.leveragers.agent":{"v":1,"name":"hibiki"}}""",
            "$A_ROOM_ID m.space.parent $A_SPACE_ID " + """{"via":["example.org"],"canonical":true}""",
        ).inOrder()
        service.forget(A_ROOM_ID)
        assertThat(service.isCreatedWithChoice(A_ROOM_ID)).isFalse()
    }

    @Test
    fun `the agent of a room created here is followed by itself, without reading anything`() = runTest {
        val server = FakeRoomAgentServer(this, child = { error("Not to be read") })
        val service = createService(server)
        service.addRoomToSpace(A_SPACE_ID, A_ROOM_ID, anAgentOffer(), AgentChoice.Existing("hibiki"))
        val room = aRoom()
        service.roomAgent(room, flowOf(false)).test {
            assertThat(awaitItem()!!.status).isEqualTo(RoomAgent.Status.Arriving)
            assertThat(awaitItem()!!.status).isEqualTo(RoomAgent.Status.Missing)
            assertThat(currentTime).isEqualTo(30_000)
            members = listOf(aRoomMember(me), aRoomMember(hibiki))
            room.givenRoomInfo(aRoomInfo(joinedMembersCount = 2, activeMembersCount = 2))
            assertThat(awaitItem()!!.status).isEqualTo(RoomAgent.Status.Here)
        }
    }

    @Test
    fun `the composer opens after 10 minutes`() = runTest {
        val service = createService(FakeRoomAgentServer(this))
        service.addRoomToSpace(A_SPACE_ID, A_ROOM_ID, anAgentOffer(), AgentChoice.Existing("hibiki"))
        service.roomAgent(aRoom(), flowOf(false)).test {
            assertThat(awaitItem()!!.isComposerClosed).isTrue()
            assertThat(awaitItem()!!.isComposerClosed).isTrue()
            assertThat(awaitItem()).isNull()
            assertThat(currentTime).isEqualTo(600_000)
        }
    }

    @Test
    fun `asking again keeps the event, dates it and starts the wait again`() = runTest {
        val server = FakeRoomAgentServer(this)
        val service = createService(server)
        service.addRoomToSpace(A_SPACE_ID, A_ROOM_ID, anAgentOffer(), AgentChoice.Existing("hibiki"))
        service.roomAgent(aRoom(), flowOf(false)).test {
            skipItems(1)
            assertThat(awaitItem()!!.status).isEqualTo(RoomAgent.Status.Missing)
            assertThat(service.askForAgent(A_ROOM_ID, AgentChoice.Existing("main")).isSuccess).isTrue()
            var agent = awaitItem()!!
            while (agent.status != RoomAgent.Status.Arriving || agent.isAsking) agent = awaitItem()!!
            assertThat(agent.agent.name).isEqualTo("main")
            assertThat(server.written.last())
                .isEqualTo("$A_SPACE_ID m.space.child $A_ROOM_ID " + """{"via":["example.org"],"com.leveragers.agent":{"v":1,"name":"main","at":1030000}}""")
        }
    }

    @Test
    fun `asking again without the current event writes nothing`() = runTest {
        val server = FakeRoomAgentServer(this, child = { throw IOException() })
        val service = createService(server)
        service.addRoomToSpace(A_SPACE_ID, A_ROOM_ID, anAgentOffer(), AgentChoice.Existing("hibiki"))
        val writtenBefore = server.written.size
        assertThat(service.askForAgent(A_ROOM_ID, AgentChoice.Existing("main")).isFailure).isTrue()
        assertThat(server.written).hasSize(writtenBefore)
    }

    @Test
    fun `a room unknown here is read once, when nobody else is in it`() = runTest {
        val server = FakeRoomAgentServer(this)
        val service = createService(server)
        repeat(2) {
            service.roomAgent(aRoom(), flowOf(false)).test {
                val first = awaitItem() ?: awaitItem()
                assertThat(first!!.status).isEqualTo(RoomAgent.Status.Arriving)
                cancelAndIgnoreRemainingEvents()
            }
        }
        assertThat(server.childReads).isEqualTo(1)
    }

    @Test
    fun `a room with other members is only read once its beginning shows, a direct message never`() = runTest {
        members = listOf(aRoomMember(me), aRoomMember(hibiki))
        val server = FakeRoomAgentServer(this)
        val service = createService(server)
        val isBeginningShown = MutableStateFlow(false)
        service.roomAgent(aRoom(joinedMembersCount = 2), isBeginningShown).test {
            assertThat(awaitItem()).isNull()
            testScheduler.advanceUntilIdle()
            assertThat(server.childReads).isEqualTo(0)
            isBeginningShown.value = true
            assertThat(awaitItem()!!.status).isEqualTo(RoomAgent.Status.Here)
        }
        createService(server).roomAgent(aRoom(isDm = true), flowOf(true)).test {
            assertThat(awaitItem()).isNull()
            testScheduler.advanceUntilIdle()
            assertThat(server.childReads).isEqualTo(1)
        }
    }

    @Test
    fun `whatever can't be read leaves the room open`() = runTest {
        val servers = listOf(
            FakeRoomAgentServer(this, child = { throw IOException() }),
            FakeRoomAgentServer(this, child = { null }),
            FakeRoomAgentServer(this, child = { """{"sender":"$me","origin_server_ts":1000000,"content":{"via":["example.org"]}}""" }),
            FakeRoomAgentServer(this, agents = { throw IOException() }),
            FakeRoomAgentServer(this, agents = { null }),
        )
        for (server in servers) {
            createService(server).roomAgent(aRoom(), flowOf(true)).test {
                assertThat(awaitItem()).isNull()
                testScheduler.advanceUntilIdle()
                expectNoEvents()
            }
        }
        membersResult = Result.failure(IOException())
        createService(FakeRoomAgentServer(this)).roomAgent(aRoom(), flowOf(true)).test {
            assertThat(awaitItem()).isNull()
            testScheduler.advanceUntilIdle()
            expectNoEvents()
        }
    }

    private var members: List<RoomMember> = listOf(aRoomMember(UserId("@camille:example.org")))
    private var membersResult: Result<List<RoomMember>>? = null

    private fun aRoom(joinedMembersCount: Long = 1, isDm: Boolean = false) = FakeBaseRoom(
        sessionId = me,
        initialRoomInfo = aRoomInfo(joinedMembersCount = joinedMembersCount, activeMembersCount = joinedMembersCount, isDm = isDm),
        getMembersResult = { membersResult ?: Result.success(members) },
    )

    private fun TestScope.createService(server: RoomAgentServer) = DefaultRoomAgentService(
        client = FakeMatrixClient(
            sessionId = me,
            sessionCoroutineScope = this,
            userIdServerNameLambda = { "example.org" },
            spaceService = FakeSpaceService(joinedParentsResult = { Result.success(listOf(aSpaceRoom(roomId = A_SPACE_ID))) }),
        ),
        server = server,
    )
}

private class FakeRoomAgentServer(
    private val scope: TestScope,
    private val agents: suspend () -> String? = { anOfferEvent() },
    private val child: suspend () -> String? = { A_CHILD_EVENT },
    private val members: suspend () -> String = { """{"joined":{}}""" },
) : RoomAgentServer {
    val written = mutableListOf<String>()
    var childReads = 0
    var failures = 0
    var failingType = "m.space.child"

    override suspend fun getStateEvent(roomId: RoomId, type: String, stateKey: String): String? = when (type) {
        "com.leveragers.agents" -> agents()
        else -> {
            childReads++
            child()
        }
    }

    override suspend fun getEvent(roomId: RoomId, eventId: EventId): String = error("Not to be read")

    override suspend fun getJoinedMembers(roomId: RoomId): String = members()

    override suspend fun putStateEvent(roomId: RoomId, type: String, stateKey: String, content: String) {
        if (type == failingType && failures > 0) {
            failures--
            throw IOException()
        }
        written.add("$roomId $type $stateKey $content")
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun now(): Long = 1_000_000 + scope.currentTime

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun elapsed(): Long = scope.currentTime
}

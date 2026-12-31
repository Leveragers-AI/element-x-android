/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.matrix.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.spaces.SpaceService
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SPACE_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.previewutils.room.aSpaceRoom
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class DefaultWorkingAgentsServiceTest {
    private val me = UserId("@camille:example.org")
    private val agent = UserId("@camille.coach:example.org")
    private val typing = MutableSharedFlow<List<UserId>>(extraBufferCapacity = 10)
    private val summaries = MutableStateFlow(listOf(aSummary(from = me, at = 1)))
    private var isOn = true

    @Test
    fun `an agent shows once it has worked for a moment, until it stops`() = runTest {
        val service = createService()
        type(agent)
        advanceTimeBy(2999.milliseconds)
        // The signal is repeated for as long as the agent works.
        type(agent)
        assertThat(service.names().value).isEmpty()
        waitForName(1.milliseconds)
        assertThat(service.names().value).containsExactly(A_ROOM_ID, "Kimi")
        type()
        assertThat(service.names().value).isEmpty()
    }

    @Test
    fun `a short job shows nothing`() = runTest {
        val service = createService()
        type(agent)
        advanceTimeBy(2.seconds)
        type()
        waitForName(1.minutes)
        assertThat(service.names().value).isEmpty()
    }

    @Test
    fun `a new message of the agent hides it, until it turns out that it goes on`() = runTest {
        val service = createService()
        type(agent)
        waitForName(3.seconds)
        // Someone else's message, then the same one again.
        summaries.value = listOf(aSummary(from = me, at = 2))
        runCurrent()
        summaries.value = listOf(aSummary(from = agent, at = 2))
        runCurrent()
        assertThat(service.names().value).isNotEmpty()
        summaries.value = listOf(aSummary(from = agent, at = 3))
        runCurrent()
        assertThat(service.names().value).isEmpty()
        advanceTimeBy(4999.milliseconds)
        assertThat(service.names().value).isEmpty()
        waitForName(1.milliseconds)
        assertThat(service.names().value).isNotEmpty()
    }

    @Test
    fun `only an agent of the person shows, in an encrypted room`() = runTest {
        val service = createService()
        for (other in listOf("@camille:example.org", "@morgane.coach:example.org", "@camille.tg-1234567890:example.org")) {
            type(UserId(other))
            waitForName(1.minutes)
            assertThat(service.names().value).isEmpty()
        }
        summaries.value = listOf(aSummary(from = me, at = 1, isEncrypted = false))
        type(agent)
        waitForName(1.minutes)
        assertThat(service.names().value).isEmpty()
    }

    @Test
    fun `a signal whose end was missed is forgotten, and the next one shows again`() = runTest {
        val service = createService()
        type(agent)
        waitForName(599.seconds)
        assertThat(service.names().value).isNotEmpty()
        waitForName(1.seconds)
        assertThat(service.names().value).isEmpty()
        type(agent)
        waitForName(3.seconds)
        assertThat(service.names().value).isNotEmpty()
    }

    @Test
    fun `no room is followed while the steps are off, nor one that was left`() = runTest {
        isOn = false
        createService()
        assertThat(typing.subscriptionCount.value).isEqualTo(0)
        isOn = true
        val service = createService()
        assertThat(typing.subscriptionCount.value).isEqualTo(1)
        type(agent)
        waitForName(3.seconds)
        summaries.value = listOf(aSummary(from = me, at = 1, membership = CurrentUserMembership.LEFT))
        runCurrent()
        assertThat(typing.subscriptionCount.value).isEqualTo(0)
        assertThat(service.names().value).isEmpty()
    }

    private fun TestScope.type(userId: UserId? = null) {
        runCurrent()
        typing.tryEmit(listOfNotNull(userId))
        runCurrent()
    }

    /** [FakeBaseRoom] takes a moment to say a name. */
    private fun TestScope.waitForName(interval: Duration) {
        advanceTimeBy(interval + 100.milliseconds)
    }

    private fun aSummary(
        from: UserId,
        at: Long,
        isEncrypted: Boolean = true,
        membership: CurrentUserMembership = CurrentUserMembership.JOINED,
    ) = aRoomSummary(
        roomId = A_ROOM_ID,
        isEncrypted = isEncrypted,
        currentUserMembership = membership,
        latestEvent = aRemoteLatestEvent(timestamp = at, senderId = from),
    )

    private fun TestScope.createService(): DefaultWorkingAgentsService {
        val client = FakeMatrixClient(
            sessionId = me,
            sessionCoroutineScope = backgroundScope,
            roomListService = FakeRoomListService(allRooms = FakeDynamicRoomList(summaries = summaries)),
            spaceService = object : SpaceService by FakeSpaceService() {
                override val topLevelSpacesFlow = MutableStateFlow(listOf(aSpaceRoom(roomId = A_SPACE_ID)))
            },
        ).apply {
            givenGetRoomResult(A_ROOM_ID, FakeBaseRoom(userDisplayNameResult = { Result.success("Kimi") }))
        }
        val server = object : RoomAgentServer {
            override suspend fun getStateEvent(roomId: RoomId, type: String, stateKey: String) =
                """{"sender":"@camille.main:example.org","content":{"v":1,"users":["$me"],"steps":$isOn}}"""

            override suspend fun getEvent(roomId: RoomId, eventId: EventId): String = error("Not to be read")

            override suspend fun getJoinedMembers(roomId: RoomId): String = error("Not to be read")

            override suspend fun putStateEvent(roomId: RoomId, type: String, stateKey: String, content: String) = error("Not to be written")

            override fun now(): Long = currentTime

            override fun elapsed(): Long = currentTime
        }
        return DefaultWorkingAgentsService(client, { typing }, StepLineSwitch(client, server)).also {
            it.names()
            runCurrent()
        }
    }
}

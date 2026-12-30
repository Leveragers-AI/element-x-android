/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.search

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.androidutils.filesize.FakeFileSizeFormatter
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.search.MessageSearchPaginationState
import io.element.android.libraries.matrix.api.search.MessageSearchResult
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.FakeSdkPendingTask
import io.element.android.libraries.matrix.test.permalink.FakePermalinkParser
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.search.FakeMessageSearch
import io.element.android.libraries.matrix.test.search.FakeMessageSearchService
import io.element.android.libraries.matrix.test.search.FakeSearchBackfillService
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RoomSearchPresenterTest {
    @Test
    fun `present - nothing is searched before something is typed`() = runTest {
        val search = FakeMessageSearch()
        val searchService = FakeMessageSearchService(search)
        createPresenter(searchService).test {
            val state = awaitItem()
            assertThat(state.queryState.text.toString()).isEmpty()
            assertThat(state.status).isEqualTo(RoomSearchStatus.Idle)
            state.queryState.edit { append("   ") }
            testScheduler.advanceTimeBy(1_000)
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(search.setQueryCallCount).isEqualTo(0)
        // Its own search, scoped to the room.
        assertThat(searchService.createMessageSearchCallCount).isEqualTo(1)
        assertThat(searchService.lastRoomId).isEqualTo(A_ROOM_ID)
    }

    @Test
    fun `present - only the last of several keystrokes is searched`() = runTest {
        val search = FakeMessageSearch()
        search.emitPaginationState(END_REACHED)
        createPresenter(FakeMessageSearchService(search)).test {
            val state = awaitItem()
            state.queryState.edit { append("quo") }
            testScheduler.advanceTimeBy(100)
            state.queryState.edit { append("te") }
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Finished }
        }
        assertThat(search.setQueryCallCount).isEqualTo(1)
        assertThat(search.lastQuery).isEqualTo("quote")
    }

    @Test
    fun `present - messages and files are shown with their sender`() = runTest {
        lateinit var search: FakeMessageSearch
        search = FakeMessageSearch(setQueryResult = {
            search.emitResults(
                listOf(
                    aResult(1),
                    aResult(2, senderId = A_USER_ID, type = aFile(caption = null)),
                    aResult(3, type = aFile(caption = "The quote of May")),
                ).toImmutableList()
            )
            search.emitPaginationState(END_REACHED)
            Result.success(Unit)
        })
        createPresenter(FakeMessageSearchService(search), RoomSearchMemory().apply { query = "quote" }).test {
            val messages = consumeItemsUntilPredicate { it.status == RoomSearchStatus.Finished }.last().messages
            assertThat(messages.map { it.eventId }).containsExactly(EventId("\$1"), EventId("\$2"), EventId("\$3")).inOrder()
            assertThat(messages.map { it.isOwn }).containsExactly(false, true, false).inOrder()
            assertThat(messages[0].senderName).isEqualTo("Bob")
            assertThat(messages[0].file).isNull()
            assertThat(messages[1].body).isNull()
            assertThat(messages[1].file?.name).isEqualTo("quote.pdf")
            assertThat(messages[2].body).isEqualTo("The quote of May")
        }
    }

    @Test
    fun `present - it stops after ten pages then searches further when asked`() = runTest {
        val search = FakeMessageSearch()
        createPresenter(FakeMessageSearchService(search), RoomSearchMemory().apply { query = "quote" }).test {
            val pausedState = consumeItemsUntilPredicate { it.status == RoomSearchStatus.Paused }.last()
            assertThat(pausedState.messages).isEmpty()
            // The first page comes with the query.
            assertThat(search.paginateCallCount).isEqualTo(9)

            pausedState.eventSink(RoomSearchEvent.SearchFurther)
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Searching }
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Paused }
            assertThat(search.paginateCallCount).isEqualTo(19)
            assertThat(search.setQueryCallCount).isEqualTo(1)
        }
    }

    @Test
    fun `present - pages are loaded by batch of messages as the list is scrolled`() = runTest {
        lateinit var search: FakeMessageSearch
        search = FakeMessageSearch(paginateResult = {
            search.emitResults((1..search.paginateCallCount * 10).map { aResult(it) }.toImmutableList())
            Result.success(Unit)
        })
        createPresenter(FakeMessageSearchService(search), RoomSearchMemory().apply { query = "quote" }).test {
            val state = consumeItemsUntilPredicate { it.status == RoomSearchStatus.Idle && it.messages.isNotEmpty() }.last()
            assertThat(state.messages).hasSize(20)
            assertThat(search.paginateCallCount).isEqualTo(2)

            state.eventSink(RoomSearchEvent.ReachedBottom)
            val nextState = consumeItemsUntilPredicate { it.status == RoomSearchStatus.Idle && it.messages.size > 20 }.last()
            assertThat(nextState.messages).hasSize(40)
        }
    }

    @Test
    fun `present - an error can be retried from the start`() = runTest {
        var isOnline = false
        lateinit var search: FakeMessageSearch
        search = FakeMessageSearch(
            setQueryResult = { if (isOnline) Result.success(Unit) else Result.failure(IllegalStateException("Failed")) },
            paginateResult = {
                search.emitPaginationState(END_REACHED)
                Result.success(Unit)
            },
        )
        createPresenter(FakeMessageSearchService(search), RoomSearchMemory().apply { query = "quote" }).test {
            val failedState = consumeItemsUntilPredicate { it.status == RoomSearchStatus.Failed }.last()
            isOnline = true
            failedState.eventSink(RoomSearchEvent.SearchFurther)
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Finished }
            assertThat(search.setQueryCallCount).isEqualTo(2)
        }
    }

    @Test
    fun `present - nothing found while the history loads isn't the end, and searches again from the start`() = runTest {
        var isLoadingHistory = true
        val search = FakeMessageSearch()
        search.emitPaginationState(END_REACHED)
        val presenter = createPresenter(
            messageSearchService = FakeMessageSearchService(search),
            memory = RoomSearchMemory().apply { query = "quote" },
            isSearchBackfillRunning = { isLoadingHistory },
        )
        presenter.test {
            val pausedState = consumeItemsUntilPredicate { it.status == RoomSearchStatus.Paused }.last()
            isLoadingHistory = false
            pausedState.eventSink(RoomSearchEvent.SearchFurther)
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Finished }
            assertThat(search.setQueryCallCount).isEqualTo(2)
        }
    }

    @Test
    fun `present - the search is picked up again in the same room`() = runTest {
        val memory = RoomSearchMemory()
        val search = FakeMessageSearch()
        search.emitPaginationState(END_REACHED)
        createPresenter(FakeMessageSearchService(search), memory).test {
            awaitItem().queryState.edit { append("quote") }
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Finished }
        }
        createPresenter(FakeMessageSearchService(search), memory).test {
            val state = awaitItem()
            assertThat(state.queryState.text.toString()).isEqualTo("quote")
            assertThat(state.status).isEqualTo(RoomSearchStatus.Searching)
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Finished }
            // Clearing it forgets it.
            state.queryState.edit { replace(0, length, "") }
            consumeItemsUntilPredicate { it.status == RoomSearchStatus.Idle }
            assertThat(memory.query).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.createPresenter(
        messageSearchService: FakeMessageSearchService,
        memory: RoomSearchMemory = RoomSearchMemory(),
        isSearchBackfillRunning: () -> Boolean = { false },
    ) = RoomSearchPresenter(
        room = FakeJoinedRoom(baseRoom = FakeBaseRoom(roomId = A_ROOM_ID)),
        matrixClient = FakeMatrixClient(
            sessionId = A_USER_ID,
            messageSearchService = messageSearchService,
            searchBackfillService = FakeSearchBackfillService(
                startSearchBackfillLambda = { Result.success(FakeSdkPendingTask(closeLambda = {})) },
                isSearchBackfillRunningLambda = isSearchBackfillRunning,
            ),
        ),
        memory = memory,
        latestEventFormatter = FakeRoomLatestEventFormatter(),
        dateFormatter = FakeDateFormatter(),
        fileSizeFormatter = FakeFileSizeFormatter(),
        permalinkParser = FakePermalinkParser(),
        dispatchers = testCoroutineDispatchers(),
    )

    private fun aResult(
        index: Int,
        senderId: UserId = A_USER_ID_2,
        type: MessageType = TextMessageType(body = "The quote", formatted = null),
    ) = MessageSearchResult(
        roomId = A_ROOM_ID,
        eventId = EventId("\$$index"),
        senderId = senderId,
        senderProfile = ProfileDetails.Ready(displayName = "Bob", displayNameAmbiguous = false, avatarUrl = null, displayedStatus = null),
        content = MessageContent(body = "body", inReplyTo = null, isEdited = false, threadInfo = null, type = type),
        timestamp = 0L,
    )

    private fun aFile(caption: String?) = FileMessageType(
        filename = "quote.pdf",
        caption = caption,
        formattedCaption = null,
        source = MediaSource("mxc://server.org/quote"),
        info = null,
    )

    private companion object {
        val END_REACHED = MessageSearchPaginationState.Idle(endReached = true)
    }
}

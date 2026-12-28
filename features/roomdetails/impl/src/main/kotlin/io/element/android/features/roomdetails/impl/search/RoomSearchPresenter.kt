/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.zacsweers.metro.Inject
import io.element.android.libraries.androidutils.filesize.FileSizeFormatter
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.api.permalink.PermalinkParser
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.search.MessageSearch
import io.element.android.libraries.matrix.api.search.MessageSearchPaginationState
import io.element.android.libraries.matrix.api.search.MessageSearchResult
import io.element.android.libraries.matrix.api.search.SearchBackfillStrategy
import io.element.android.libraries.matrix.api.timeline.item.event.AudioMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.FileMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.ImageMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.MessageTypeWithAttachment
import io.element.android.libraries.matrix.api.timeline.item.event.StickerMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VideoMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.VoiceMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getAvatarUrl
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.matrix.ui.components.AttachmentThumbnailType
import io.element.android.libraries.matrix.ui.messages.toPlainText
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

/** The number of messages found in the room before waiting for the list to be scrolled. */
internal const val ROOM_SEARCH_BATCH_SIZE = 20

/** The number of pages read in a row, of every room's messages, before asking whether to search further. */
internal const val ROOM_SEARCH_MAX_PAGES = 10

private val QUERY_DEBOUNCE = 250.milliseconds

/** The SDK reports the results of a page slightly after the end of its loading. */
private val RESULTS_SETTLE_DELAY = 100.milliseconds

@Inject
class RoomSearchPresenter(
    private val room: JoinedRoom,
    private val matrixClient: MatrixClient,
    private val memory: RoomSearchMemory,
    private val latestEventFormatter: RoomLatestEventFormatter,
    private val dateFormatter: DateFormatter,
    private val fileSizeFormatter: FileSizeFormatter,
    private val permalinkParser: PermalinkParser,
    private val dispatchers: CoroutineDispatchers,
) : Presenter<RoomSearchState> {
    @Composable
    override fun present(): RoomSearchState {
        val coroutineScope = rememberCoroutineScope()
        val queryState = remember { TextFieldState(memory.query) }
        // Its own search, the one of the home screen keeps its results.
        val messageSearch = remember { matrixClient.messageSearchService.createMessageSearch(coroutineScope, room.roomId) }
        val furtherRequests = remember { Channel<Unit>(Channel.CONFLATED) }
        var status by remember { mutableStateOf(if (memory.query.isBlank()) RoomSearchStatus.Idle else RoomSearchStatus.Searching) }

        val results by messageSearch.results.collectAsState()
        var formatted by remember { mutableStateOf(FormattedResults(persistentListOf(), persistentListOf())) }
        LaunchedEffect(results) {
            val messages = withContext(dispatchers.computation) {
                results.distinctBy { it.eventId }.map { it.toRoomSearchMessage() }.toImmutableList()
            }
            formatted = FormattedResults(results, messages)
        }

        StartSearchBackfill()

        LaunchedEffect(Unit) {
            snapshotFlow { queryState.text.toString().trim() }
                .distinctUntilChanged()
                .collectLatest { query ->
                    memory.query = query
                    if (query.isEmpty()) {
                        status = RoomSearchStatus.Idle
                        return@collectLatest
                    }
                    status = RoomSearchStatus.Searching
                    // Superseded keystrokes cancel this before it searches.
                    delay(QUERY_DEBOUNCE)
                    var isNewSearch = true
                    var messageCount = ROOM_SEARCH_BATCH_SIZE
                    while (true) {
                        val newStatus = messageSearch.search(query.takeIf { isNewSearch }, messageCount)
                        // Requests made while searching are already fulfilled.
                        furtherRequests.tryReceive()
                        status = newStatus
                        furtherRequests.receive()
                        status = RoomSearchStatus.Searching
                        // After an error the SDK's list of pages can't be trusted, and past its end the history may have brought more: start again.
                        isNewSearch = newStatus == RoomSearchStatus.Failed || messageSearch.hasReachedEnd()
                        if (!isNewSearch) {
                            messageCount = messageSearch.results.value.size + ROOM_SEARCH_BATCH_SIZE
                        }
                    }
                }
        }

        fun handleEvent(event: RoomSearchEvent) {
            when (event) {
                RoomSearchEvent.ReachedBottom -> if (status == RoomSearchStatus.Idle) furtherRequests.trySend(Unit)
                RoomSearchEvent.SearchFurther -> if (status == RoomSearchStatus.Paused || status == RoomSearchStatus.Failed) furtherRequests.trySend(Unit)
            }
        }

        val isSearching = queryState.text.isNotBlank()
        return RoomSearchState(
            queryState = queryState,
            messages = if (isSearching) formatted.messages else persistentListOf(),
            status = when {
                !isSearching -> RoomSearchStatus.Idle
                // Don't tell that there is nothing while the results are being prepared.
                formatted.results != results -> RoomSearchStatus.Searching
                else -> status
            },
            eventSink = ::handleEvent,
        )
    }

    private data class FormattedResults(
        val results: ImmutableList<MessageSearchResult>,
        val messages: ImmutableList<RoomSearchMessage>,
    )

    /**
     * Loads pages until [messageCount] messages of the room are found. The SDK only searches every room at once, so a page can bring none.
     *
     * @param newQuery the query to start with, or null to go on with the current one.
     * @param messageCount the number of messages of the room to reach, with the ones already found.
     */
    private suspend fun MessageSearch.search(newQuery: String?, messageCount: Int): RoomSearchStatus {
        var pageCount = 0
        if (newQuery != null) {
            // This loads the first page.
            setQuery(newQuery).onFailure {
                // Without the error, it can hold what was searched for.
                Timber.e("Could not search the messages of the room")
                return RoomSearchStatus.Failed
            }
            pageCount++
        }
        while (pageCount < ROOM_SEARCH_MAX_PAGES && !hasReachedEnd() && results.value.size < messageCount) {
            paginate().onFailure {
                Timber.e(it, "Could not search further in the messages of the room")
                return RoomSearchStatus.Failed
            }
            pageCount++
        }
        delay(RESULTS_SETTLE_DELAY)
        return when {
            // Nothing found while the history loads doesn't mean that there is nothing.
            hasReachedEnd() && results.value.isEmpty() && matrixClient.searchBackfillService.isSearchBackfillRunning() -> RoomSearchStatus.Paused
            hasReachedEnd() -> RoomSearchStatus.Finished
            results.value.size >= messageCount -> RoomSearchStatus.Idle
            else -> RoomSearchStatus.Paused
        }
    }

    private suspend fun MessageSearch.hasReachedEnd(): Boolean {
        val state = paginationState.first { it is MessageSearchPaginationState.Idle }
        return state == MessageSearchPaginationState.Idle(endReached = true)
    }

    @Composable
    private fun StartSearchBackfill() {
        DisposableEffect(Unit) {
            // It may already be running for the search of the home screen.
            val task = matrixClient.searchBackfillService.startSearchBackfill(SearchBackfillStrategy.FOREGROUND)
                .onFailure { Timber.w("Could not start search backfill, it may already be running.") }
                .getOrNull()
            onDispose { task?.close() }
        }
    }

    private fun MessageSearchResult.toRoomSearchMessage(): RoomSearchMessage {
        val isOwn = matrixClient.isMe(senderId)
        val senderName = senderProfile.getDisambiguatedDisplayName(senderId)
        val attachment = (content as? MessageContent)?.type as? MessageTypeWithAttachment
        val body = if (attachment != null) {
            attachment.caption?.let { attachment.toPlainText(permalinkParser, default = it) }
        } else {
            latestEventFormatter.format(
                latestEvent = LatestEventValue.Remote(
                    timestamp = timestamp,
                    content = content,
                    senderId = senderId,
                    senderProfile = senderProfile,
                    isOwn = isOwn,
                ),
                // The sender has its own line, no need to repeat it before the message.
                isDmRoom = true,
            )?.toString()
        }
        return RoomSearchMessage(
            eventId = eventId,
            senderName = senderName,
            senderAvatar = AvatarData(id = senderId.value, name = senderName, url = senderProfile.getAvatarUrl(), size = AvatarSize.TimelineSender),
            isOwn = isOwn,
            formattedTimestamp = dateFormatter.format(timestamp = timestamp, mode = DateFormatterMode.TimeOrDate, useRelative = true),
            body = body,
            file = attachment?.toRoomSearchFile(),
        )
    }

    private fun MessageTypeWithAttachment.toRoomSearchFile(): RoomSearchFile = when (this) {
        is ImageMessageType -> file(info?.size, AttachmentThumbnailType.Image, info?.thumbnailSource ?: source, info?.blurhash)
        is StickerMessageType -> file(info?.size, AttachmentThumbnailType.Image, info?.thumbnailSource ?: source, info?.blurhash)
        is VideoMessageType -> file(info?.size, AttachmentThumbnailType.Video, info?.thumbnailSource, info?.blurhash)
        is AudioMessageType -> file(info?.size, AttachmentThumbnailType.Audio)
        is VoiceMessageType -> file(info?.size, AttachmentThumbnailType.Voice)
        is FileMessageType -> file(info?.size, AttachmentThumbnailType.File)
    }

    private fun MessageTypeWithAttachment.file(
        size: Long?,
        thumbnailType: AttachmentThumbnailType,
        thumbnailSource: MediaSource? = null,
        blurhash: String? = null,
    ) = RoomSearchFile(
        name = filename,
        formattedSize = size?.let(fileSizeFormatter::format),
        thumbnailType = thumbnailType,
        thumbnailSource = thumbnailSource,
        blurhash = blurhash,
    )
}

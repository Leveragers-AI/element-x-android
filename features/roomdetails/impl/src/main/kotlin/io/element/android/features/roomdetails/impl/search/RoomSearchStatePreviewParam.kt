/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.ui.components.AttachmentThumbnailType
import kotlinx.collections.immutable.toImmutableList

class RoomSearchStatePreviewParam : PreviewParameterProvider<RoomSearchState> {
    override val values: Sequence<RoomSearchState>
        get() = sequenceOf(
            aRoomSearchState(query = "", messages = emptyList(), status = RoomSearchStatus.Idle),
            aRoomSearchState(),
            aRoomSearchState(messages = emptyList(), status = RoomSearchStatus.Searching),
            aRoomSearchState(messages = emptyList(), status = RoomSearchStatus.Paused),
            aRoomSearchState(messages = emptyList(), status = RoomSearchStatus.Finished),
            aRoomSearchState(messages = emptyList(), status = RoomSearchStatus.Failed),
        )
}

internal fun aRoomSearchState(
    query: String = "devis",
    messages: List<RoomSearchMessage> = listOf(
        aRoomSearchMessage(eventId = EventId("\$1"), body = "Le devis est prêt, le total est sur la deuxième page."),
        aRoomSearchMessage(eventId = EventId("\$2"), body = null, file = aRoomSearchFile()),
        aRoomSearchMessage(eventId = EventId("\$3"), isOwn = true, body = "Voici le devis du mois de mai", file = aRoomSearchFile()),
    ),
    status: RoomSearchStatus = RoomSearchStatus.Finished,
    eventSink: (RoomSearchEvent) -> Unit = {},
) = RoomSearchState(
    queryState = TextFieldState(query),
    messages = messages.toImmutableList(),
    status = status,
    eventSink = eventSink,
)

internal fun aRoomSearchMessage(
    eventId: EventId = EventId("\$1"),
    senderName: String = "Alice",
    isOwn: Boolean = false,
    body: String? = "A message",
    file: RoomSearchFile? = null,
) = RoomSearchMessage(
    eventId = eventId,
    senderName = senderName,
    senderAvatar = AvatarData(id = "@alice:server.org", name = senderName, size = AvatarSize.TimelineSender),
    isOwn = isOwn,
    formattedTimestamp = "12:00",
    body = body,
    file = file,
)

internal fun aRoomSearchFile() = RoomSearchFile(
    name = "devis-mai.pdf",
    formattedSize = "300 kB",
    thumbnailType = AttachmentThumbnailType.File,
    thumbnailSource = null,
    blurhash = null,
)

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Immutable
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.media.MediaSource
import io.element.android.libraries.matrix.ui.components.AttachmentThumbnailType
import kotlinx.collections.immutable.ImmutableList

/**
 * Leveragers: searches the messages of one room.
 */
@Immutable
data class RoomSearchState(
    val queryState: TextFieldState,
    val messages: ImmutableList<RoomSearchMessage>,
    val status: RoomSearchStatus,
    val eventSink: (RoomSearchEvent) -> Unit,
)

enum class RoomSearchStatus {
    /** Nothing to search, or more messages to load when the list is scrolled. */
    Idle,
    Searching,

    /** It stopped by itself, there may be more to find. */
    Paused,

    /** Everything has been searched. */
    Finished,
    Failed,
}

@Immutable
data class RoomSearchMessage(
    val eventId: EventId,
    val senderName: String,
    val senderAvatar: AvatarData,
    val isOwn: Boolean,
    val formattedTimestamp: String,
    /** The text of the message, or the caption of the file. */
    val body: String?,
    val file: RoomSearchFile?,
)

@Immutable
data class RoomSearchFile(
    val name: String,
    val formattedSize: String?,
    val thumbnailType: AttachmentThumbnailType,
    val thumbnailSource: MediaSource?,
    val blurhash: String?,
)

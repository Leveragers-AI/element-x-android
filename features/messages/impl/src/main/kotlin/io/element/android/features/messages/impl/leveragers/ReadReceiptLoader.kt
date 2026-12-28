/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.runtime.Stable
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.OwnReadReceipt
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import kotlinx.coroutines.flow.first
import timber.log.Timber

/** Leveragers: loads what the user has read in the room, on any of their devices. */
@Stable
fun interface ReadReceiptLoader {
    /** Waits until the app has caught up with the server: what was read on other devices is unknown before that. Null if it can't be known. */
    suspend fun load(): OwnReadReceipt?
}

@ContributesBinding(RoomScope::class)
class DefaultReadReceiptLoader(
    private val room: JoinedRoom,
    private val matrixClient: MatrixClient,
) : ReadReceiptLoader {
    override suspend fun load(): OwnReadReceipt? {
        matrixClient.roomListService.state.first { it == RoomListService.State.Running }
        return room.loadOwnReadReceipt()
            .onFailure { Timber.w(it, "Failed to load the read receipt of the user in ${room.roomId}") }
            .getOrNull()
    }
}

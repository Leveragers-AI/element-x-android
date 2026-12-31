/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.impl.RustMatrixClient
import io.element.android.libraries.matrix.impl.util.cancelAndDestroy
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import org.matrix.rustcomponents.sdk.TypingNotificationsListener
import timber.log.Timber

/** Leveragers: who types in a room, without opening it as `JoinedRoom` does, with a timeline. */
fun interface RoomTypingLink {
    /** Nothing until the next typing signal. */
    fun typingMembers(roomId: RoomId): Flow<List<UserId>>
}

@ContributesBinding(SessionScope::class)
class DefaultRoomTypingLink(
    private val client: MatrixClient,
    private val dispatchers: CoroutineDispatchers,
) : RoomTypingLink {
    override fun typingMembers(roomId: RoomId): Flow<List<UserId>> = callbackFlow {
        fun onFailure(e: Exception) = Timber.w(e, "Could not follow who types in room $roomId")
        val room = tryOrNull(::onFailure) { (client as RustMatrixClient).innerClient.getRoom(roomId.value) }
        val subscription = tryOrNull(::onFailure) {
            room?.subscribeToTypingNotifications(object : TypingNotificationsListener {
                override fun call(typingUserIds: List<String>) {
                    trySend(typingUserIds.map(::UserId))
                }
            })
        }
        awaitClose {
            subscription?.cancelAndDestroy()
            room?.destroy()
        }
    }.flowOn(dispatchers.io)
}

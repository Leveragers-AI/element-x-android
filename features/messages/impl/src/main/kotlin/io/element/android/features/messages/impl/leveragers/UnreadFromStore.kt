/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import android.net.Uri
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.net.HttpURLConnection
import java.net.URL

/**
 * Leveragers: reads and writes the message a room is marked as unread from, see [UnreadFromContent].
 * The SDK only knows the `unread` field, hence the direct requests to the homeserver.
 */
interface UnreadFromStore {
    /** The message the room is marked as unread from, null without one or when it can't be read. */
    suspend fun read(roomId: RoomId): EventId?

    /** Marks the room as unread, [eventId] being the first unread message. */
    suspend fun write(roomId: RoomId, eventId: EventId): Result<Unit>

    /**
     * Clears the mark. Not with [io.element.android.libraries.matrix.api.room.BaseRoom.setUnreadFlag], which does nothing until a
     * sync has told the SDK about a mark it didn't write.
     */
    suspend fun clear(roomId: RoomId): Result<Unit>
}

@ContributesBinding(SessionScope::class)
class DefaultUnreadFromStore(
    private val client: MatrixClient,
    private val sessionStore: SessionStore,
    private val dispatchers: CoroutineDispatchers,
) : UnreadFromStore {
    override suspend fun read(roomId: RoomId): EventId? {
        return (send(roomId, body = null) as? Response.Success)?.content?.let(UnreadFromContent::parse)
    }

    override suspend fun write(roomId: RoomId, eventId: EventId): Result<Unit> = replace(roomId, UnreadFromContent.of(eventId))

    override suspend fun clear(roomId: RoomId): Result<Unit> = replace(roomId, UnreadFromContent.cleared)

    private suspend fun replace(roomId: RoomId, content: String): Result<Unit> {
        return when (send(roomId, body = content)) {
            is Response.Success -> Result.success(Unit)
            Response.Unauthorized,
            Response.Failed -> Result.failure(IllegalStateException("Failed changing the unread mark of room $roomId"))
        }
    }

    private sealed interface Response {
        data class Success(val content: String) : Response

        /** The homeserver refused the access token (it may have just expired). */
        data object Unauthorized : Response
        data object Failed : Response
    }

    /** Reads the account data, or replaces it when there is a [body]. */
    private suspend fun send(roomId: RoomId, body: String?): Response {
        val response = sendOnce(roomId, body)
        if (response != Response.Unauthorized) return response
        // This request doesn't go through the SDK, which renews the access token when the homeserver refuses it.
        // So let an SDK request renew it, then try once more with the new one.
        Timber.i("The access token was refused for the unread mark of $roomId, retrying once.")
        client.getUserProfile()
        return sendOnce(roomId, body)
    }

    private suspend fun sendOnce(roomId: RoomId, body: String?): Response = withContext(dispatchers.io) {
        val session = sessionStore.getSession(client.sessionId.value) ?: return@withContext Response.Failed
        // Not through the app's HTTP client, whose logs could show the access token.
        val url = Uri.parse(session.homeserverUrl).buildUpon()
            .appendEncodedPath("_matrix/client/v3/user")
            .appendPath(session.userId)
            .appendPath("rooms")
            .appendPath(roomId.value)
            .appendPath("account_data")
            .appendPath(UnreadFromContent.EVENT_TYPE)
            .build()
            .toString()
        try {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = TIMEOUT_MILLIS
                connection.readTimeout = TIMEOUT_MILLIS
                connection.setRequestProperty("Authorization", "Bearer ${session.accessToken}")
                if (body != null) {
                    connection.requestMethod = "PUT"
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json")
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                when (val statusCode = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> Response.Success(connection.inputStream.bufferedReader().use { it.readText() })
                    HttpURLConnection.HTTP_UNAUTHORIZED -> Response.Unauthorized
                    else -> {
                        Timber.w("The unread mark request of $roomId failed with status $statusCode")
                        Response.Failed
                    }
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            Timber.w(e, "The unread mark request of $roomId failed")
            Response.Failed
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000
    }
}

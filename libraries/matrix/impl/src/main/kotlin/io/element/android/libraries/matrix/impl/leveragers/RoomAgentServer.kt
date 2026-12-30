/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import android.net.Uri
import android.os.SystemClock
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Leveragers: the requests [DefaultRoomAgentService] needs and the SDK doesn't offer, and the clocks. */
interface RoomAgentServer {
    /** A state event with its sender and date, `null` if there is none. Throws an [IOException] when it can't be read. */
    suspend fun getStateEvent(roomId: RoomId, type: String, stateKey: String): String?

    /** An event of a room, encrypted if it is. Throws an [IOException] when it can't be read. */
    suspend fun getEvent(roomId: RoomId, eventId: EventId): String

    /** The members of a room with their pictures. Throws an [IOException] when they can't be read. */
    suspend fun getJoinedMembers(roomId: RoomId): String

    /** Writes a state event. Throws an [IOException] when it can't be written. */
    suspend fun putStateEvent(roomId: RoomId, type: String, stateKey: String, content: String)

    /** The date of the phone, which may be wrong. */
    fun now(): Long

    /** Milliseconds since the phone started. */
    fun elapsed(): Long
}

/** With [HttpURLConnection], not the app's HTTP client, whose logs could show the access token. Statuses only are logged. */
@ContributesBinding(SessionScope::class)
class DefaultRoomAgentServer(
    private val client: MatrixClient,
    private val sessionStore: SessionStore,
    private val dispatchers: CoroutineDispatchers,
) : RoomAgentServer {
    override suspend fun getStateEvent(roomId: RoomId, type: String, stateKey: String): String? {
        val response = request("GET", statePath(roomId, type, stateKey) + "?format=event")
        return if (response.status == HttpURLConnection.HTTP_NOT_FOUND) null else response.bodyOrThrow()
    }

    override suspend fun getEvent(roomId: RoomId, eventId: EventId): String =
        request("GET", "rooms/${Uri.encode(roomId.value)}/event/${Uri.encode(eventId.value)}").bodyOrThrow()

    override suspend fun getJoinedMembers(roomId: RoomId): String =
        request("GET", "rooms/${Uri.encode(roomId.value)}/joined_members").bodyOrThrow()

    override suspend fun putStateEvent(roomId: RoomId, type: String, stateKey: String, content: String) {
        request("PUT", statePath(roomId, type, stateKey), content).bodyOrThrow()
    }

    override fun now(): Long = System.currentTimeMillis()

    override fun elapsed(): Long = SystemClock.elapsedRealtime()

    private fun statePath(roomId: RoomId, type: String, stateKey: String) =
        "rooms/${Uri.encode(roomId.value)}/state/${Uri.encode(type)}/${Uri.encode(stateKey)}"

    private suspend fun request(method: String, path: String, content: String? = null): Response {
        val response = requestOnce(method, path, content)
        if (response.status != HttpURLConnection.HTTP_UNAUTHORIZED) return response
        // This request doesn't go through the SDK, which renews the access token when the homeserver refuses it.
        // So let an SDK request renew it, then try once more with the new one.
        client.getUserProfile()
        return requestOnce(method, path, content)
    }

    private suspend fun requestOnce(method: String, path: String, content: String?): Response = withContext(dispatchers.io) {
        val session = sessionStore.getSession(client.sessionId.value) ?: throw IOException("No session")
        val connection = URL("${session.homeserverUrl.trimEnd('/')}/_matrix/client/v3/$path").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            if (content != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(content.toByteArray()) }
            }
            val status = connection.responseCode
            Response(status, if (status == HttpURLConnection.HTTP_OK) connection.inputStream.bufferedReader().use { it.readText() } else null)
        } finally {
            connection.disconnect()
        }
    }

    private class Response(val status: Int, private val body: String?) {
        fun bodyOrThrow(): String = body ?: throw IOException("The homeserver answered with status $status")
    }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000
    }
}

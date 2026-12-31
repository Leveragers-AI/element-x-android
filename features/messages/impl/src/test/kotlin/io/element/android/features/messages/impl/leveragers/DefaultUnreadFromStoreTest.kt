/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

// Robolectric, for the Uri of the requests.
class DefaultUnreadFromStoreTest : RobolectricTest() {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `read gives the chosen message`() = runTest {
        server.enqueue(MockResponse().setBody(UnreadFromContent.of(AN_EVENT_ID)))
        assertThat(createStore().read(A_ROOM_ID)).isEqualTo(AN_EVENT_ID)
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.requestUrl!!.pathSegments).isEqualTo(
            listOf("_matrix", "client", "v3", "user", A_SESSION_ID.value, "rooms", A_ROOM_ID.value, "account_data", "m.marked_unread")
        )
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer $TOKEN")
    }

    @Test
    fun `write replaces the account data`() = runTest {
        server.enqueue(MockResponse().setBody("{}"))
        assertThat(createStore().write(A_ROOM_ID, AN_EVENT_ID).isSuccess).isTrue()
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("PUT")
        assertThat(request.getHeader("Content-Type")).isEqualTo("application/json")
        assertThat(request.body.readUtf8()).isEqualTo(UnreadFromContent.of(AN_EVENT_ID))
    }

    @Test
    fun `clear replaces the account data, without the message`() = runTest {
        server.enqueue(MockResponse().setBody("{}"))
        assertThat(createStore().clear(A_ROOM_ID).isSuccess).isTrue()
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("PUT")
        assertThat(request.body.readUtf8()).isEqualTo("""{"unread":false}""")
    }

    @Test
    fun `a refused token is renewed by the SDK, then the request is sent again with the new one`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setBody("{}"))
        val sessionStore = createSessionStore()
        val client = object : ClientWithProfile() {
            override suspend fun onProfileRequested() {
                sessionStore.addSession(sessionData(NEW_TOKEN))
            }
        }
        assertThat(createStore(sessionStore, client).write(A_ROOM_ID, AN_EVENT_ID).isSuccess).isTrue()
        assertThat(server.takeRequest().getHeader("Authorization")).isEqualTo("Bearer $TOKEN")
        val retry = server.takeRequest()
        assertThat(retry.getHeader("Authorization")).isEqualTo("Bearer $NEW_TOKEN")
        assertThat(retry.body.readUtf8()).isEqualTo(UnreadFromContent.of(AN_EVENT_ID))
    }

    @Test
    fun `a token refused twice is a failure`() = runTest {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(401)) }
        assertThat(createStore().write(A_ROOM_ID, AN_EVENT_ID).isFailure).isTrue()
        assertThat(server.requestCount).isEqualTo(2)
    }

    @Test
    fun `any other error is a failure, without another try`() = runTest {
        repeat(2) { server.enqueue(MockResponse().setResponseCode(500)) }
        assertThat(createStore().write(A_ROOM_ID, AN_EVENT_ID).isFailure).isTrue()
        assertThat(server.requestCount).isEqualTo(1)
        assertThat(createStore().read(A_ROOM_ID)).isNull()
    }

    @Test
    fun `an unreachable homeserver is a failure`() = runTest {
        val store = createStore()
        server.shutdown()
        assertThat(store.write(A_ROOM_ID, AN_EVENT_ID).isFailure).isTrue()
        assertThat(store.read(A_ROOM_ID)).isNull()
    }

    private abstract class ClientWithProfile(
        private val client: FakeMatrixClient = FakeMatrixClient(),
    ) : MatrixClient by client {
        override val sessionId: SessionId = A_SESSION_ID
        abstract suspend fun onProfileRequested()
        override suspend fun getUserProfile(): Result<MatrixUser> {
            onProfileRequested()
            return client.getUserProfile()
        }
    }

    private fun sessionData(token: String) = aSessionData(sessionId = A_SESSION_ID.value, accessToken = token)
        .copy(homeserverUrl = server.url("/").toString())

    private fun createSessionStore() = InMemorySessionStore(initialList = listOf(sessionData(TOKEN)))

    private fun TestScope.createStore(
        sessionStore: InMemorySessionStore = createSessionStore(),
        client: MatrixClient = FakeMatrixClient(),
    ) = DefaultUnreadFromStore(
        client = client,
        sessionStore = sessionStore,
        dispatchers = testCoroutineDispatchers(),
    )

    private companion object {
        const val TOKEN = "aToken"
        const val NEW_TOKEN = "aNewToken"
    }
}

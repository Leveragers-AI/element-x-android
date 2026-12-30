/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SPACE_ID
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
import java.io.IOException

private const val TOKEN = "aToken"
private const val NEW_TOKEN = "aNewToken"

class DefaultRoomAgentServerTest : RobolectricTest() {
    private lateinit var webServer: MockWebServer

    @Before
    fun setUp() {
        webServer = MockWebServer()
        webServer.start()
    }

    @After
    fun tearDown() {
        webServer.shutdown()
    }

    @Test
    fun `a state event is read whole, with an empty state key`() = runTest {
        webServer.enqueue(MockResponse().setBody("anEvent"))
        assertThat(createServer().getStateEvent(A_SPACE_ID, "com.leveragers.agents", "")).isEqualTo("anEvent")
        val request = webServer.takeRequest()
        assertThat(request.method).isEqualTo("GET")
        assertThat(request.requestUrl!!.pathSegments)
            .containsExactly("_matrix", "client", "v3", "rooms", A_SPACE_ID.value, "state", "com.leveragers.agents", "")
            .inOrder()
        assertThat(request.requestUrl!!.queryParameter("format")).isEqualTo("event")
        assertThat(request.getHeader("Authorization")).isEqualTo("Bearer $TOKEN")
    }

    @Test
    fun `a state event that doesn't exist is null, any other error a failure`() = runTest {
        webServer.enqueue(MockResponse().setResponseCode(404))
        assertThat(createServer().getStateEvent(A_SPACE_ID, "com.leveragers.agents", "")).isNull()
        webServer.enqueue(MockResponse().setResponseCode(500))
        assertThat(runCatchingExceptions { createServer().getStateEvent(A_SPACE_ID, "com.leveragers.agents", "") }.exceptionOrNull())
            .isInstanceOf(IOException::class.java)
    }

    @Test
    fun `an event is read by its identifier`() = runTest {
        webServer.enqueue(MockResponse().setBody("anEvent"))
        assertThat(createServer().getEvent(A_ROOM_ID, AN_EVENT_ID)).isEqualTo("anEvent")
        assertThat(webServer.takeRequest().requestUrl!!.pathSegments)
            .containsExactly("_matrix", "client", "v3", "rooms", A_ROOM_ID.value, "event", AN_EVENT_ID.value)
            .inOrder()
    }

    @Test
    fun `a state event is written`() = runTest {
        webServer.enqueue(MockResponse().setBody("{}"))
        createServer().putStateEvent(A_SPACE_ID, "m.space.child", A_ROOM_ID.value, """{"via":["é"]}""")
        val request = webServer.takeRequest()
        assertThat(request.method).isEqualTo("PUT")
        assertThat(request.requestUrl!!.pathSegments)
            .containsExactly("_matrix", "client", "v3", "rooms", A_SPACE_ID.value, "state", "m.space.child", A_ROOM_ID.value)
            .inOrder()
        assertThat(request.body.readUtf8()).isEqualTo("""{"via":["é"]}""")
    }

    @Test
    fun `a refused token is renewed by the SDK, then the request is sent once more`() = runTest {
        webServer.enqueue(MockResponse().setResponseCode(401))
        webServer.enqueue(MockResponse().setBody("{}"))
        val sessionStore = createSessionStore()
        val fakeClient = FakeMatrixClient()
        val client = object : MatrixClient by fakeClient {
            override suspend fun getUserProfile(): Result<MatrixUser> {
                sessionStore.addSession(sessionData(NEW_TOKEN))
                return fakeClient.getUserProfile()
            }
        }
        createServer(sessionStore, client).putStateEvent(A_SPACE_ID, "m.space.child", A_ROOM_ID.value, "{}")
        assertThat(webServer.takeRequest().getHeader("Authorization")).isEqualTo("Bearer $TOKEN")
        assertThat(webServer.takeRequest().getHeader("Authorization")).isEqualTo("Bearer $NEW_TOKEN")
    }

    private fun sessionData(token: String) = aSessionData(sessionId = A_SESSION_ID.value, accessToken = token)
        .copy(homeserverUrl = webServer.url("/").toString())

    private fun createSessionStore() = InMemorySessionStore(initialList = listOf(sessionData(TOKEN)))

    private fun TestScope.createServer(
        sessionStore: InMemorySessionStore = createSessionStore(),
        client: MatrixClient = FakeMatrixClient(),
    ) = DefaultRoomAgentServer(client = client, sessionStore = sessionStore, dispatchers = testCoroutineDispatchers())
}

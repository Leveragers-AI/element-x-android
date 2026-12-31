/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.encryption

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.core.extensions.runCatchingExceptions
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

/** Leveragers: when the homeserver says that a setup may be taken up again (RecoveryAccountServer.kt). */
class RecoveryAccountServerTest {
    private val answers = mutableMapOf<String, EscrowHttpResponse>()
    private val deleted = mutableListOf<String>()
    private val http = object : EscrowHttp {
        override suspend fun get(url: String, accessToken: String) =
            answers[url.substringAfterLast("/account_data/").substringAfterLast("/v3/")] ?: NOT_FOUND

        override suspend fun post(url: String, accessToken: String, jsonBody: String) = error("unexpected POST")

        override suspend fun delete(url: String, accessToken: String): Int {
            deleted += url
            return if (url.endsWith("/refused")) 403 else 200
        }
    }
    private val server = HttpRecoveryAccountServer("https://example.org/", "@camille:example.org", accessToken = { "token" }, http = http)

    @Test
    fun `an account without anything, or with everything left on, lost its setup by accident`() = runTest {
        assertThat(server.isWithoutRecoveryByAccident()).isTrue()
        given("m.secret_storage.default_key", "{}")
        given("m.key_backup", """{"enabled":true}""")
        given("m.org.matrix.custom.backup_disabled", """{"disabled":false}""")
        given("io.element.recovery", """{"enabled":true}""")
        assertThat(server.isWithoutRecoveryByAccident()).isTrue()
        assertThat(server.hasRecoveryKey()).isFalse()
    }

    @Test
    fun `a recovery key, or a mark left by the person, is respected`() = runTest {
        for ((type, content) in listOf(
            "m.secret_storage.default_key" to """{"key":"abc"}""",
            "m.key_backup" to """{"enabled":false}""",
            "m.key_backup" to """{"enabled":"unclear"}""",
            "m.org.matrix.custom.backup_disabled" to """{"disabled":true}""",
            "io.element.recovery" to """{"enabled":false}""",
        )) {
            answers.clear()
            given(type, content)
            assertWithMessage("$type $content").that(server.isWithoutRecoveryByAccident()).isFalse()
        }
    }

    @Test
    fun `an unclear answer is never taken for an absence`() {
        for (answer in listOf(
            EscrowHttpResponse(500, null),
            EscrowHttpResponse(401, """{"errcode":"M_UNKNOWN_TOKEN"}"""),
            EscrowHttpResponse(200, "<html>"),
            EscrowHttpResponse(404, "<html>"),
            EscrowHttpResponse(404, """{"errcode":"M_UNRECOGNIZED"}"""),
        )) {
            answers["m.secret_storage.default_key"] = answer
            answers["room_keys/version"] = answer
            assertThrows("$answer", IOException::class.java) { runTest { server.isWithoutRecoveryByAccident() } }
            assertThrows("$answer", IOException::class.java) { runTest { server.keyBackup() } }
        }
    }

    @Test
    fun `the key backup`() = runTest {
        assertThat(server.keyBackup()).isNull()
        given("room_keys/version", """{"version":"3","count":12,"etag":"1","algorithm":"m.megolm_backup.v1.curve25519-aes-sha2","auth_data":{}}""")
        assertThat(server.keyBackup()).isEqualTo(ServerKeyBackup(version = "3", count = 12))
        given("room_keys/version", """{"version":"3"}""")
        assertThat(runCatchingExceptions { server.keyBackup() }.exceptionOrNull()).isInstanceOf(IOException::class.java)

        server.deleteKeyBackup("3")
        assertThat(deleted).containsExactly("https://example.org/_matrix/client/v3/room_keys/version/3")
        assertThat(runCatchingExceptions { server.deleteKeyBackup("refused") }.exceptionOrNull()).isInstanceOf(IOException::class.java)
    }

    private fun given(path: String, body: String) {
        answers[path] = EscrowHttpResponse(200, body)
    }

    private companion object {
        val NOT_FOUND = EscrowHttpResponse(404, """{"errcode":"M_NOT_FOUND"}""")
    }
}

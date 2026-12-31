/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.encryption

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.impl.fixtures.fakes.FakeFfiClient
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class RecoveryKeyEscrowLauncherTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val sealedCopy by lazy { File(temporaryFolder.root, "copy.json") }
    private var status = 503
    private var keyIdStatus = 200
    private var posts = 0
    private val http = object : EscrowHttp {
        override suspend fun get(url: String, accessToken: String) = EscrowHttpResponse(keyIdStatus, """{"key":"key-id"}""")

        override suspend fun post(url: String, accessToken: String, jsonBody: String): Int {
            posts++
            return status
        }

        override suspend fun delete(url: String, accessToken: String): Int = error("unexpected DELETE")
    }

    @Test
    fun `a copy waiting for its next attempt is sent at once`() = runTest {
        val launcher = aLauncher()
        launcher.send("EsTc new key")
        runCurrent()
        assertThat(posts).isEqualTo(1)
        assertThat(sealedCopy.exists()).isTrue()

        status = 200
        assertThat(launcher.flush()).isTrue()
        assertThat(posts).isEqualTo(2)
        assertThat(sealedCopy.exists()).isFalse()
        assertThat(currentTime).isEqualTo(0)
    }

    @Test
    fun `a copy the homeserver refused is tried once more, and nothing is sent without a copy`() = runTest {
        status = 403
        val launcher = aLauncher()
        assertThat(launcher.flush()).isTrue()
        assertThat(posts).isEqualTo(0)

        launcher.send("EsTc new key")
        runCurrent()
        assertThat(launcher.flush()).isFalse()
        assertThat(posts).isEqualTo(2)
        assertThat(sealedCopy.exists()).isTrue()

        status = 200
        assertThat(launcher.flush()).isTrue()
    }

    @Test
    fun `a copy that could not even be sealed is not taken for a sent one`() = runTest {
        keyIdStatus = 403
        val launcher = aLauncher()
        launcher.send("EsTc new key")
        assertThat(launcher.flush()).isFalse()
        assertThat(posts).isEqualTo(0)
        assertThat(sealedCopy.exists()).isFalse()
        assertThat(launcher.flush()).isFalse()
    }

    private fun TestScope.aLauncher() = RecoveryKeyEscrowLauncher(
        client = FakeFfiClient(),
        sessionCoroutineScope = backgroundScope,
        ioDispatcher = StandardTestDispatcher(testScheduler),
        sealedCopyFile = sealedCopy,
        recipient = RECIPIENT,
        http = http,
    )

    private companion object {
        const val RECIPIENT = "BJNxnRz4OxHM6yQnNKy4oGDPeIo-oKE6b-ELCmfN-b39QLBTJyiONkFkOFlHlyn6M2qwgEXxmKugjfmoD31mxbI"
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.loggedin

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.test.sync.FakeSyncService
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class SyncStallTest {
    @Test
    fun `stalled 15 s after starting without a response`() = runTest {
        val syncService = FakeSyncService(SyncState.Running)
        syncService.stalls().test {
            assertThat(awaitItem()).isFalse()
            advanceTimeBy(14.seconds)
            expectNoEvents()
            advanceTimeBy(1.seconds + 1.milliseconds)
            assertThat(awaitItem()).isTrue()
        }
    }

    @Test
    fun `not stalled 30 s after a response, stalled at 45 s, then back at the next response`() = runTest {
        val syncService = FakeSyncService(SyncState.Running)
        syncService.stalls().test {
            assertThat(awaitItem()).isFalse()
            runCurrent()
            advanceTimeBy(1.seconds)
            syncService.emitHeartBeat()
            advanceTimeBy(30.seconds)
            expectNoEvents()
            advanceTimeBy(15.seconds + 1.milliseconds)
            assertThat(awaitItem()).isTrue()
            syncService.emitHeartBeat()
            runCurrent()
            assertThat(awaitItem()).isFalse()
        }
    }

    @Test
    fun `never stalled while the sync isn't running, and no longer once it stops`() = runTest {
        val syncService = FakeSyncService(SyncState.Idle)
        syncService.stalls().test {
            assertThat(awaitItem()).isFalse()
            advanceTimeBy(60.seconds)
            expectNoEvents()
            syncService.emitSyncState(SyncState.Running)
            advanceTimeBy(16.seconds)
            assertThat(awaitItem()).isTrue()
            syncService.emitSyncState(SyncState.Terminated)
            runCurrent()
            assertThat(awaitItem()).isFalse()
            // Restarted: 15 s again.
            syncService.emitSyncState(SyncState.Running)
            advanceTimeBy(14.seconds)
            expectNoEvents()
            advanceTimeBy(2.seconds)
            assertThat(awaitItem()).isTrue()
        }
    }
}

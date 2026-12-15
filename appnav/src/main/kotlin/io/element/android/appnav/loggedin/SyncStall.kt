/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.loggedin

import io.element.android.libraries.matrix.api.sync.SyncService
import io.element.android.libraries.matrix.api.sync.SyncState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import timber.log.Timber
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Leveragers: the first response after starting the sync comes within a second. */
internal val SYNC_FIRST_RESPONSE_DELAY = 15.seconds

/** Leveragers: the homeserver answers each long poll of the sync within 30 seconds, even when nothing happens. */
internal val SYNC_NEXT_RESPONSE_DELAY = 45.seconds

/**
 * Leveragers: whether the running sync has stopped getting responses, as in the iOS app (`SyncStallDetector`).
 *
 * On a Wi-Fi that no longer reaches the internet, the SDK's requests can time out again and again without the sync
 * ever going offline. True once the sync has had no response for [SYNC_FIRST_RESPONSE_DELAY] after starting or
 * [SYNC_NEXT_RESPONSE_DELAY] after the previous one, false again at the next response or when the sync stops.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun SyncService.stalls(): Flow<Boolean> =
    syncState
        .map { it == SyncState.Running }
        .distinctUntilChanged()
        .flatMapLatest { isRunning ->
            if (!isRunning) {
                flowOf(false)
            } else {
                heartBeat
                    .map { SYNC_NEXT_RESPONSE_DELAY }
                    .onStart { emit(SYNC_FIRST_RESPONSE_DELAY) }
                    .transformLatest { responseDelay: Duration ->
                        emit(false)
                        // Cancelled by the next response.
                        delay(responseDelay)
                        Timber.w("No sync response for $responseDelay, the homeserver looks unreachable.")
                        emit(true)
                    }
            }
        }
        .distinctUntilChanged()

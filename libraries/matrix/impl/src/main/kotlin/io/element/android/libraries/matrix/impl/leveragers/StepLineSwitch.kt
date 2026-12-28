/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import timber.log.Timber

/**
 * Leveragers: whether the person sees what their agents are doing, as the main one says it in their space.
 *
 * @param me the person.
 * @param server where their space is read.
 * @param spaceIds the spaces the person joined, empty when they aren't known yet.
 */
internal class StepLineSwitch(
    private val me: UserId,
    private val server: RoomAgentServer,
    private val spaceIds: suspend () -> List<RoomId>,
) {
    private data class Reading(val mainAgent: UserId?, val at: Long)

    private var last: Reading? = null

    /** The main agent that says it is on, `null` when it is off. What was read before stands when it can't be read again. */
    suspend fun mainAgent(): UserId? {
        last?.takeIf { server.elapsed() - it.at < READING_INTERVAL_MILLIS }?.let { return it.mainAgent }
        val spaceIds = spaceIds()
        val events = spaceIds.map { spaceId ->
            runCatchingExceptions { server.getStateEvent(spaceId, StepLineAccounts.FEATURES_EVENT_TYPE, "") }
                .onFailure { Timber.w(it, "Could not read the features of space $spaceId") }
        }
        val mainAgent = events.firstNotNullOfOrNull { event -> event.getOrNull()?.let { StepLineAccounts.switchedOnBy(it, me) } }
        if (mainAgent != null || spaceIds.isNotEmpty() && events.all { it.isSuccess }) {
            last = Reading(mainAgent, server.elapsed())
        }
        return last?.mainAgent
    }

    private companion object {
        /** Between two readings: the server itself takes ten minutes to write a change. */
        const val READING_INTERVAL_MILLIS = 300_000L
    }
}

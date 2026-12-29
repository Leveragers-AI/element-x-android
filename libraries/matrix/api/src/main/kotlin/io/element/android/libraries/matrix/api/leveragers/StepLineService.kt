/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.leveragers

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.BaseRoom
import kotlinx.coroutines.flow.StateFlow

/**
 * Leveragers: while the agent of a room works, one short sentence about what it is doing. The messages are those of Element
 * Web and of the iOS app, see LEVERAGERS.md.
 */
fun interface StepLineService {
    /** The one of this room, for as long as the session lives: a reader who comes back finds the sentence of the moment. */
    fun stepLines(room: BaseRoom): StepLines
}

/** Leveragers: what the agent of one room is doing. In memory only. To be called from the main thread. */
interface StepLines {
    val state: StateFlow<StepLineState>

    /**
     * The agent is only asked what it is doing for a room on screen, and a moment after.
     *
     * @param screen what shows the room: there may be several for a moment.
     * @param isOnScreen whether it still does.
     */
    fun setOnScreen(screen: Any, isOnScreen: Boolean)

    /** The message of the agent takes the place of its sentence, until its next step. */
    fun agentHasWritten()

    /** What the typing signal says. */
    fun setAgentWorking(isWorking: Boolean)
}

/**
 * Leveragers: what is known of the agent of a room.
 *
 * @property agentId the agent told that this device looks at the room, `null` when nothing is to be shown for this person.
 * @property line the sentence to show now.
 * @property isWithAgentOnly nobody else is in the room: there, the dots of the agent take the place of the sentence to come.
 * @property isAgentWorking kept for a reader who comes back, who knows nobody who types until the next typing signal.
 * @property workingSince when the agent began the work of the moment, in milliseconds since the epoch, null once it is over.
 * @property mayBeDone the agent has just written: nothing says yet if it goes on.
 */
@Immutable
data class StepLineState(
    val agentId: UserId?,
    val line: String?,
    val isWithAgentOnly: Boolean,
    val isAgentWorking: Boolean,
    val workingSince: Long?,
    val mayBeDone: Boolean,
) {
    companion object {
        /** Before anything is known, and for whoever isn't shown anything. */
        val Unknown = StepLineState(
            agentId = null,
            line = null,
            isWithAgentOnly = false,
            isAgentWorking = false,
            workingSince = null,
            mayBeDone = false,
        )
    }
}

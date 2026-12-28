/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.leveragers

import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.StepLineService
import io.element.android.libraries.matrix.api.leveragers.StepLineState
import io.element.android.libraries.matrix.api.leveragers.StepLines
import io.element.android.libraries.matrix.api.room.BaseRoom
import kotlinx.coroutines.flow.MutableStateFlow

class FakeStepLineService(
    private val stepLines: StepLines = FakeStepLines(),
) : StepLineService {
    override fun stepLines(room: BaseRoom): StepLines = stepLines
}

class FakeStepLines(
    initialState: StepLineState = aStepLineState(),
) : StepLines {
    override val state = MutableStateFlow(initialState)

    val screens = mutableSetOf<Any>()
    val workingSignals = mutableListOf<Boolean>()
    var answersCount = 0
        private set

    override fun setOnScreen(screen: Any, isOnScreen: Boolean) {
        if (isOnScreen) screens.add(screen) else screens.remove(screen)
    }

    override fun agentHasWritten() {
        answersCount++
        state.value = state.value.copy(line = null, mayBeDone = true)
    }

    override fun setAgentWorking(isWorking: Boolean) {
        workingSignals.add(isWorking)
    }
}

fun aStepLineState(
    agentId: UserId? = null,
    line: String? = null,
    isWithAgentOnly: Boolean = false,
    isAgentWorking: Boolean = false,
    workingSince: Long? = null,
    mayBeDone: Boolean = false,
) = StepLineState(
    agentId = agentId,
    line = line,
    isWithAgentOnly = isWithAgentOnly,
    isAgentWorking = isAgentWorking,
    workingSince = workingSince,
    mayBeDone = mayBeDone,
)

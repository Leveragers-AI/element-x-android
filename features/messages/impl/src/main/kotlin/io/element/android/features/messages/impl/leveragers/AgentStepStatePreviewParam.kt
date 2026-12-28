/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails

class AgentStepStatePreviewParam : PreviewParameterProvider<AgentStepState> {
    override val values: Sequence<AgentStepState>
        get() = sequenceOf(
            anAgentStepState(line = null),
            anAgentStepState(),
            anAgentStepState(line = "I'm comparing the prices of the three suppliers with last year's"),
            anAgentStepState(joinsLastMessage = true),
            anAgentStepState(workingMinutes = 2),
            anAgentStepState(line = "I'm comparing the prices of the three suppliers with last year's", workingMinutes = 12),
        )
}

internal fun anAgentStepState(
    line: String? = "I'm reading the quote again",
    joinsLastMessage: Boolean = false,
    workingMinutes: Int = 0,
) = UserId("@camille.hibiki:example.org").let { agentId ->
    AgentStepState(
        agentId = agentId,
        agentProfile = ProfileDetails.Ready(displayName = "Hibiki", displayNameAmbiguous = false, avatarUrl = null, displayedStatus = null),
        agentAvatar = AvatarData(id = agentId.value, name = "Hibiki", url = null, size = AvatarSize.TimelineSender),
        line = line,
        workingMinutes = workingMinutes,
        joinsLastMessage = joinsLastMessage,
    )
}

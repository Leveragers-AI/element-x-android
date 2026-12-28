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

class AgentBubbleStatePreviewParam : PreviewParameterProvider<AgentBubbleState> {
    override val values: Sequence<AgentBubbleState>
        get() = sequenceOf(
            anAgentBubbleState(line = null),
            anAgentBubbleState(),
            anAgentBubbleState(line = "I'm comparing the prices of the three suppliers with last year's"),
            anAgentBubbleState(joinsLastMessage = true),
        )
}

internal fun anAgentBubbleState(
    line: String? = "I'm reading the quote again",
    joinsLastMessage: Boolean = false,
) = UserId("@camille.hibiki:example.org").let { agentId ->
    AgentBubbleState(
        agentId = agentId,
        agentProfile = ProfileDetails.Ready(displayName = "Hibiki", displayNameAmbiguous = false, avatarUrl = null, displayedStatus = null),
        agentAvatar = AvatarData(id = agentId.value, name = "Hibiki", url = null, size = AvatarSize.TimelineSender),
        line = line,
        joinsLastMessage = joinsLastMessage,
    )
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.runtime.Immutable
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails

/**
 * Leveragers: the agent of the room at work.
 *
 * @property agentId the agent.
 * @property agentProfile its name and its avatar, as above its messages.
 * @property agentAvatar the avatar to show.
 * @property line what it is doing, `null` until it says it: the dots alone.
 * @property workingMinutes how long it has been working, in whole minutes.
 * @property joinsLastMessage the agent wrote the last message: the next one joins it, without avatar nor name.
 */
@Immutable
data class AgentStepState(
    val agentId: UserId,
    val agentProfile: ProfileDetails,
    val agentAvatar: AvatarData,
    val line: String?,
    val workingMinutes: Int,
    val joinsLastMessage: Boolean,
)

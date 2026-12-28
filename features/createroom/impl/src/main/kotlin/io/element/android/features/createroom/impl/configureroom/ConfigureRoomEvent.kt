/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.createroom.impl.configureroom

import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.spaces.SpaceRoom
import io.element.android.libraries.matrix.ui.media.AvatarAction

sealed interface ConfigureRoomEvent {
    data class JoinRuleChanged(val joinRuleItem: JoinRuleItem) : ConfigureRoomEvent
    data object CreateRoom : ConfigureRoomEvent
    data class HandleAvatarAction(val action: AvatarAction) : ConfigureRoomEvent
    data class SetParentSpace(val space: SpaceRoom?) : ConfigureRoomEvent
    data object CancelCreateRoom : ConfigureRoomEvent

    // Leveragers: loads the spaces again, after they couldn't be loaded or none came.
    data object ReloadSpaces : ConfigureRoomEvent

    // Leveragers: who answers in the room.
    data class ChooseAgent(val choice: AgentChoice) : ConfigureRoomEvent

    // Leveragers: with a single agent, creates the room of a new one at once.
    data object CreateRoomForNewAgent : ConfigureRoomEvent
}

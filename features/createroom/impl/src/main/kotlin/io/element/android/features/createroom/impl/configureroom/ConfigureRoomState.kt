/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.createroom.impl.configureroom

import androidx.compose.foundation.text.input.TextFieldState
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.spaces.SpaceRoom
import io.element.android.libraries.matrix.ui.media.AvatarAction
import io.element.android.libraries.matrix.ui.room.address.RoomAddressValidity
import io.element.android.libraries.permissions.api.PermissionsState
import kotlinx.collections.immutable.ImmutableList

data class ConfigureRoomState(
    val isSpace: Boolean,
    // Leveragers: whether the access options (and the address of a public room) are offered.
    val showsAccessOptions: Boolean,
    val config: CreateRoomConfig,
    val roomName: TextFieldState,
    val topic: TextFieldState,
    val roomAddress: TextFieldState,
    val avatarActions: ImmutableList<AvatarAction>,
    val createRoomAction: AsyncAction<RoomId>,
    val cameraPermissionState: PermissionsState,
    val roomAddressValidity: RoomAddressValidity,
    val homeserverName: String,
    val availableJoinRules: ImmutableList<JoinRuleItem>,
    val spaces: ImmutableList<SpaceRoom>,
    // Leveragers: whether the room can only be created in a space, and whether the spaces are still loading.
    val requiresSpace: Boolean,
    val isLoadingSpaces: Boolean,
    // Leveragers: whether the spaces couldn't be loaded, rather than there being none.
    val hasFailedToLoadSpaces: Boolean,
    // Leveragers: who can answer in the room, null without the list of our server.
    val agentChoice: AgentChoiceState?,
    val eventSink: (ConfigureRoomEvent) -> Unit
) {
    // Leveragers: a room waits for its space when it can't be created outside of one.
    val hasSpaceIfRequired: Boolean = !requiresSpace || config.parentSpace != null

    val isValid: Boolean = (config.roomName?.isNotEmpty() == true || agentChoice?.isNewAgent == true) &&
        (config.visibilityState is RoomVisibilityState.Private || roomAddressValidity == RoomAddressValidity.Valid) &&
        config.visibilityState.joinRuleItem in availableJoinRules &&
        hasSpaceIfRequired

    // Leveragers: the user can't add a room to any space, so no room can be created.
    val hasNoSpaceToCreateIn: Boolean = requiresSpace && !isLoadingSpaces && config.parentSpace == null && spaces.isEmpty()
}

/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.loggedin

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.features.messages.api.leveragers.FailedVoiceMessage
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.permissions.api.localnetwork.LocalNetworkPermissionDialog
import io.element.android.libraries.push.api.PusherRegistrationFailure

open class LoggedInStatePreviewParam : PreviewParameterProvider<LoggedInState> {
    override val values: Sequence<LoggedInState>
        get() = sequenceOf(
            aLoggedInState(),
            aLoggedInState(syncIndicatorState = SyncIndicatorState.Syncing),
            aLoggedInState(syncIndicatorState = SyncIndicatorState.ServerUnreachable),
            aLoggedInState(pusherRegistrationState = AsyncData.Failure(PusherRegistrationFailure.NoDistributorsAvailable())),
            aLoggedInState(localNetworkPermissionDialog = LocalNetworkPermissionDialog.Rationale),
            aLoggedInState(localNetworkPermissionDialog = LocalNetworkPermissionDialog.Settings),
            aLoggedInState(failedVoiceMessage = aFailedVoiceMessage()),
        )
}

fun aLoggedInState(
    syncIndicatorState: SyncIndicatorState = SyncIndicatorState.Hidden,
    pusherRegistrationState: AsyncData<Unit> = AsyncData.Uninitialized,
    localNetworkPermissionDialog: LocalNetworkPermissionDialog = LocalNetworkPermissionDialog.None,
    failedVoiceMessage: FailedVoiceMessage? = null,
    eventSink: (LoggedInEvent) -> Unit = {},
) = LoggedInState(
    syncIndicatorState = syncIndicatorState,
    pusherRegistrationState = pusherRegistrationState,
    ignoreRegistrationError = false,
    localNetworkPermissionDialog = localNetworkPermissionDialog,
    failedVoiceMessage = failedVoiceMessage,
    eventSink = eventSink,
)

fun aFailedVoiceMessage(
    threadRootId: ThreadId? = null,
    roomName: String? = "Room name",
) = FailedVoiceMessage(
    sessionId = SessionId("@alice:example.com"),
    roomId = RoomId("!room:example.com"),
    threadRootId = threadRootId,
    roomName = roomName,
)

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.api.leveragers

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import kotlinx.coroutines.flow.Flow

/** Leveragers: the voice messages recorded but not sent yet. They are kept in their conversation when it is left, even if they could not be sent. */
interface VoiceMessagesInProgress {
    /** The failure to tell the user about, if any: never while its conversation is displayed, as the composer tells it there. */
    fun failureToReport(sessionId: SessionId): Flow<FailedVoiceMessage?>

    /** The user has been told. */
    fun onFailureReported(failedVoiceMessage: FailedVoiceMessage)
}

/** Leveragers: a voice message which could not be sent. The thread is the one it was recorded in, null for the room itself. */
data class FailedVoiceMessage(
    val sessionId: SessionId,
    val roomId: RoomId,
    val threadRootId: ThreadId?,
    val roomName: String?,
)

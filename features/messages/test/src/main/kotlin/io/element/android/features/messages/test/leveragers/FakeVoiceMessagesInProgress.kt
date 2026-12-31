/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.test.leveragers

import io.element.android.features.messages.api.leveragers.FailedVoiceMessage
import io.element.android.features.messages.api.leveragers.VoiceMessagesInProgress
import io.element.android.libraries.matrix.api.core.SessionId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeVoiceMessagesInProgress : VoiceMessagesInProgress {
    private val failedVoiceMessage = MutableStateFlow<FailedVoiceMessage?>(null)

    fun givenFailure(failure: FailedVoiceMessage) {
        failedVoiceMessage.value = failure
    }

    override fun failureToReport(sessionId: SessionId): Flow<FailedVoiceMessage?> = failedVoiceMessage.map { failure ->
        failure?.takeIf { it.sessionId == sessionId }
    }

    override fun onFailureReported(failedVoiceMessage: FailedVoiceMessage) {
        this.failedVoiceMessage.compareAndSet(failedVoiceMessage, null)
    }
}

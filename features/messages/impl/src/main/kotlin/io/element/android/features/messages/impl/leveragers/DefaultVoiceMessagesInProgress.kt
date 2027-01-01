/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.features.messages.api.leveragers.FailedVoiceMessage
import io.element.android.features.messages.api.leveragers.VoiceMessagesInProgress
import io.element.android.libraries.di.annotations.AppCoroutineScope
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.voicerecorder.api.VoiceRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Leveragers: the voice message of each conversation, from its recording until it's sent or deleted. It lives as long as the session, not the screen.
 * Hence the [AppScope]: the graph of the session is created again along with the activity.
 */
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class DefaultVoiceMessagesInProgress(
    @AppCoroutineScope private val appCoroutineScope: CoroutineScope,
) : VoiceMessagesInProgress {
    /** A room, or a thread of a room: each has its own composer. */
    data class Conversation(
        val sessionId: SessionId,
        val roomId: RoomId,
        val threadRootId: ThreadId?,
    )

    private val voiceMessages = MutableStateFlow<Map<Conversation, VoiceMessageInProgress>>(emptyMap())

    /** To be called from the main thread. */
    fun get(
        conversation: Conversation,
        sessionCoroutineScope: CoroutineScope,
        createRecorder: () -> VoiceRecorder,
    ): VoiceMessageInProgress {
        return voiceMessages.value[conversation] ?: VoiceMessageInProgress(createRecorder()).also { voiceMessage ->
            voiceMessages.update { it + (conversation to voiceMessage) }
            sessionCoroutineScope.coroutineContext.job.invokeOnCompletion {
                // Signed out
                voiceMessages.update { it - conversation }
                appCoroutineScope.launch { voiceMessage.recorder.deleteRecording() }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun failureToReport(sessionId: SessionId): Flow<FailedVoiceMessage?> = voiceMessages
        .flatMapLatest { voiceMessages ->
            val failures = voiceMessages.filterKeys { it.sessionId == sessionId }.values.map { it.failureToReport }
            if (failures.isEmpty()) flowOf(null) else combine(failures) { it.filterNotNull().firstOrNull() }
        }
        .distinctUntilChanged()

    override fun onFailureReported(failedVoiceMessage: FailedVoiceMessage) {
        val conversation = with(failedVoiceMessage) { Conversation(sessionId, roomId, threadRootId) }
        voiceMessages.value[conversation]?.onFailureReported()
    }
}

/** The voice message of one conversation. Its own recorder holds the recording. */
class VoiceMessageInProgress(val recorder: VoiceRecorder) {
    /**
     * @property isSending whether it's being sent, hence can't change any more.
     * @property hasFailed whether the last sending failed: the composer says so until another one, or until the voice message is deleted.
     * @property failure the same one, until the user has been told.
     */
    data class Status(
        val isSending: Boolean = false,
        val hasFailed: Boolean = false,
        val failure: FailedVoiceMessage? = null,
    )

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    /** How many screens show the conversation: there may be two for a moment. */
    private val displayCount = MutableStateFlow(0)

    /** The failure, unless the conversation is displayed. */
    val failureToReport: Flow<FailedVoiceMessage?> = combine(_status, displayCount) { status, count -> status.failure.takeIf { count == 0 } }

    /** Returns false if it's already being sent. */
    fun startSending(): Boolean = !_status.getAndUpdate { if (it.isSending) it else Status(isSending = true) }.isSending

    fun onSendingFinished(failure: FailedVoiceMessage?) = _status.update { Status(hasFailed = failure != null, failure = failure) }

    /** Whatever the outcome, even cancelled along the way: the voice message, if still there, can be sent again. */
    fun onSendingStopped() = _status.update { it.copy(isSending = false) }

    fun onFailureReported() = _status.update { it.copy(failure = null) }

    fun onDeleted() = _status.update { Status() }

    fun onDisplayed() = displayCount.update { it + 1 }

    fun onHidden() = displayCount.update { it - 1 }
}

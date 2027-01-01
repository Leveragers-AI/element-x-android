/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.voicemessages.composer

import android.Manifest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesBinding
import im.vector.app.features.analytics.plan.Composer
import io.element.android.appconfig.VoiceMessageConfig
import io.element.android.features.messages.api.MessageComposerContext
import io.element.android.features.messages.api.leveragers.FailedVoiceMessage
import io.element.android.features.messages.api.timeline.voicemessages.composer.VoiceMessageComposerEvent
import io.element.android.features.messages.api.timeline.voicemessages.composer.VoiceMessageComposerPresenter
import io.element.android.features.messages.api.timeline.voicemessages.composer.VoiceMessageComposerState
import io.element.android.features.messages.impl.leveragers.DefaultVoiceMessagesInProgress
import io.element.android.libraries.audio.api.AudioFocus
import io.element.android.libraries.audio.api.AudioFocusRequester
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.mediaupload.api.MediaSenderFactory
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.VoiceMessagePlayerEvent
import io.element.android.libraries.textcomposer.model.VoiceMessageRecorderEvent
import io.element.android.libraries.textcomposer.model.VoiceMessageState
import io.element.android.libraries.voiceplayer.api.VoiceMessageException
import io.element.android.libraries.voicerecorder.api.VoiceRecorder
import io.element.android.libraries.voicerecorder.api.VoiceRecorderState
import io.element.android.services.analytics.api.AnalyticsService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@AssistedInject
class DefaultVoiceMessageComposerPresenter(
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    @Assisted timelineMode: Timeline.Mode,
    private val room: JoinedRoom,
    voiceMessagesInProgress: DefaultVoiceMessagesInProgress,
    voiceRecorderProvider: () -> VoiceRecorder,
    private val analyticsService: AnalyticsService,
    private val audioFocus: AudioFocus,
    mediaSenderFactory: MediaSenderFactory,
    private val player: VoiceMessageComposerPlayer,
    private val messageComposerContext: MessageComposerContext,
    permissionsPresenterFactory: PermissionsPresenter.Factory
) : VoiceMessageComposerPresenter {
    @ContributesBinding(RoomScope::class)
    @AssistedFactory
    interface Factory : VoiceMessageComposerPresenter.Factory {
        override fun create(timelineMode: Timeline.Mode): DefaultVoiceMessageComposerPresenter
    }

    private val permissionsPresenter = permissionsPresenterFactory.create(Manifest.permission.RECORD_AUDIO)
    private var pendingEvent: VoiceMessageRecorderEvent.Start? = null
    private val mediaSender = mediaSenderFactory.create(timelineMode)

    // Leveragers: it outlives the screen, so what is recorded or being sent is found again when coming back.
    private val conversation = DefaultVoiceMessagesInProgress.Conversation(
        sessionId = room.sessionId,
        roomId = room.roomId,
        threadRootId = (timelineMode as? Timeline.Mode.Thread)?.threadRootId,
    )
    private val voiceMessage = voiceMessagesInProgress.get(conversation, sessionCoroutineScope, voiceRecorderProvider)
    private val voiceRecorder = voiceMessage.recorder

    @Composable
    override fun present(): VoiceMessageComposerState {
        val localCoroutineScope = rememberCoroutineScope()
        val recorderState by voiceRecorder.state.collectAsState()
        val playerState by player.state.collectAsState(initial = VoiceMessageComposerPlayer.State.Initial)
        val keepScreenOn by remember { derivedStateOf { recorderState is VoiceRecorderState.Recording } }
        val permissionState by rememberUpdatedState(permissionsPresenter.present())
        val status by voiceMessage.status.collectAsState()

        DisposableEffect(Unit) {
            voiceMessage.onDisplayed()
            onDispose {
                voiceMessage.onHidden()
                // The microphone never outlives the screen.
                sessionCoroutineScope.finishRecording()
            }
        }

        LaunchedEffect(recorderState) {
            val recording = recorderState as? VoiceRecorderState.Finished
                ?: return@LaunchedEffect
            player.setMedia(recording.file.path)
        }

        LaunchedEffect(status.failure) {
            // Leveragers: the composer tells it, no need for an alert once the room is left.
            if (status.failure != null) voiceMessage.onFailureReported()
        }

        LaunchedEffect(permissionState.permissionGranted) {
            if (permissionState.permissionGranted) {
                val event = pendingEvent
                if (event != null) {
                    localCoroutineScope.startRecording()
                    pendingEvent = null
                }
            }
        }

        fun handleLifecycleEvent(event: Lifecycle.Event) {
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    sessionCoroutineScope.finishRecording()
                    player.pause()
                }
                Lifecycle.Event.ON_CREATE,
                Lifecycle.Event.ON_START,
                Lifecycle.Event.ON_RESUME,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY,
                Lifecycle.Event.ON_ANY -> Unit
            }
        }

        fun handleVoiceMessageRecorderEvent(event: VoiceMessageRecorderEvent) {
            pendingEvent = null
            // Leveragers: what is being sent can't change any more.
            if (voiceMessage.status.value.isSending) return
            when (event) {
                VoiceMessageRecorderEvent.Start -> {
                    Timber.v("Voice message record button pressed")
                    when {
                        permissionState.permissionGranted -> {
                            localCoroutineScope.startRecording()
                        }
                        else -> {
                            Timber.i("Voice message permission needed")
                            pendingEvent = VoiceMessageRecorderEvent.Start
                            permissionState.eventSink(PermissionsEvent.RequestPermissions)
                        }
                    }
                }
                VoiceMessageRecorderEvent.Stop -> {
                    Timber.v("Voice message stop button pressed")
                    localCoroutineScope.finishRecording()
                }
                VoiceMessageRecorderEvent.Cancel -> {
                    Timber.v("Voice message cancel button tapped")
                    localCoroutineScope.cancelRecording()
                }
            }
        }

        fun handleVoiceMessagePlayerEvent(event: VoiceMessagePlayerEvent) {
            localCoroutineScope.launch {
                when (event) {
                    VoiceMessagePlayerEvent.Play -> player.play()
                    VoiceMessagePlayerEvent.Pause -> player.pause()
                    is VoiceMessagePlayerEvent.Seek -> player.seek(event.position)
                }
            }
        }

        fun sendVoiceMessage(inReplyToEventId: EventId?) {
            if (voiceRecorder.state.value is VoiceRecorderState.Idle) {
                trackMissingRecording()
                return
            }
            if (!voiceMessage.startSending()) {
                return
            }
            player.pause()
            analyticsService.captureComposerEvent()
            sessionCoroutineScope.launch {
                // Leveragers: a voice message can be sent without pausing it first.
                if (voiceRecorder.state.value is VoiceRecorderState.Recording) {
                    finishRecording().join()
                }
                val recording = voiceRecorder.state.value as? VoiceRecorderState.Finished
                    ?: return@launch trackMissingRecording()
                val result = sendMessage(
                    file = recording.file,
                    mimeType = recording.mimeType,
                    waveform = recording.waveform,
                    inReplyToEventId = inReplyToEventId,
                )
                // Signing out is not a failure to tell the user about.
                ensureActive()
                voiceMessage.onSendingFinished(
                    failure = if (result.isFailure) {
                        with(conversation) { FailedVoiceMessage(sessionId, roomId, threadRootId, roomName = room.roomInfoFlow.value.name) }
                    } else {
                        null
                    }
                )
            }.invokeOnCompletion {
                voiceMessage.onSendingStopped()
            }
        }

        fun handleEvent(event: VoiceMessageComposerEvent) {
            when (event) {
                is VoiceMessageComposerEvent.RecorderEvent -> handleVoiceMessageRecorderEvent(event.recorderEvent)
                is VoiceMessageComposerEvent.PlayerEvent -> handleVoiceMessagePlayerEvent(event.playerEvent)
                is VoiceMessageComposerEvent.SendVoiceMessage -> {
                    // Capture reply info eagerly before any coroutine dispatch, since CloseSpecialMode
                    // may reset composerMode before the coroutine runs.
                    val inReplyToEventId = (messageComposerContext.composerMode as? MessageComposerMode.Reply)?.eventId
                    localCoroutineScope.launch {
                        sendVoiceMessage(inReplyToEventId)
                    }
                }
                VoiceMessageComposerEvent.DeleteVoiceMessage -> if (!voiceMessage.status.value.isSending) {
                    voiceMessage.onDeleted()
                    player.pause()
                    localCoroutineScope.deleteRecording()
                }
                VoiceMessageComposerEvent.DismissPermissionsRationale -> {
                    permissionState.eventSink(PermissionsEvent.CloseDialog)
                }
                VoiceMessageComposerEvent.AcceptPermissionRationale -> {
                    permissionState.eventSink(PermissionsEvent.OpenSystemSettingAndCloseDialog)
                }
                is VoiceMessageComposerEvent.LifecycleEvent -> handleLifecycleEvent(event.event)
            }
        }

        return VoiceMessageComposerState(
            voiceMessageState = when (val state = recorderState) {
                is VoiceRecorderState.Recording -> VoiceMessageState.Recording(
                    duration = state.elapsedTime,
                    levels = state.levels
                        // Keep only the last 128 samples for display, else we can have a crash
                        .takeLast(128)
                        .toImmutableList(),
                )
                is VoiceRecorderState.Finished ->
                    previewState(
                        playerState = playerState,
                        recorderState = state,
                        isSending = status.isSending,
                        hasFailed = status.hasFailed,
                    )
                VoiceRecorderState.Idle -> VoiceMessageState.Idle
            },
            showPermissionRationaleDialog = permissionState.showDialog,
            keepScreenOn = keepScreenOn,
            eventSink = ::handleEvent,
        )
    }

    @Composable
    private fun previewState(
        playerState: VoiceMessageComposerPlayer.State,
        recorderState: VoiceRecorderState.Finished,
        isSending: Boolean,
        hasFailed: Boolean,
    ): VoiceMessageState {
        val showCursor by remember(playerState.isStopped, isSending) { derivedStateOf { !playerState.isStopped && !isSending } }
        val playerTime by remember(playerState, recorderState) { derivedStateOf { displayTime(playerState, recorderState) } }
        val waveform by remember(recorderState) { derivedStateOf { recorderState.finishedWaveform() } }

        val duration = playerState.durationMs?.milliseconds ?: recorderState.duration

        return VoiceMessageState.Preview(
            isSending = isSending,
            hasFailed = hasFailed,
            canResume = !isSending && !hasFailed && recorderState.duration < VoiceMessageConfig.maxVoiceMessageDuration,
            isPlaying = playerState.isPlaying,
            showCursor = showCursor,
            playbackProgress = playerState.progress,
            time = playerTime,
            duration = duration,
            waveform = waveform,
        )
    }

    private fun CoroutineScope.startRecording() = launch {
        // Stop any voice message being played, otherwise it would be captured by the recording.
        player.pauseAnyPlayback()
        try {
            audioFocus.requestAudioFocus(AudioFocusRequester.RecordVoiceMessage) {
                // something else grabbed focus (phone call, etc) - finish gracefully
                // so the user keeps their partial recording, and can resume it
                sessionCoroutineScope.finishRecording()
            }
            voiceRecorder.startRecord()
        } catch (e: SecurityException) {
            audioFocus.releaseAudioFocus()
            Timber.e(e, "Voice message error")
            analyticsService.trackError(VoiceMessageException.PermissionMissing("Expected permission to record but none", e))
        }
    }

    private fun CoroutineScope.finishRecording() = launch {
        voiceRecorder.stopRecord()
        audioFocus.releaseAudioFocus()
    }

    private fun CoroutineScope.cancelRecording() = launch {
        voiceRecorder.stopRecord(cancelled = true)
        audioFocus.releaseAudioFocus()
    }

    private fun CoroutineScope.deleteRecording() = launch {
        voiceRecorder.deleteRecording()
    }

    private suspend fun sendMessage(
        file: File,
        mimeType: String,
        waveform: List<Float>,
        inReplyToEventId: EventId? = null,
    ): Result<Unit> {
        val result = mediaSender.sendVoiceMessage(
            uri = file.toUri(),
            mimeType = mimeType,
            waveForm = waveform,
            inReplyToEventId = inReplyToEventId,
        )

        if (result.isFailure) {
            Timber.e(result.exceptionOrNull(), "Voice message error")
            return result
        }

        voiceRecorder.deleteRecording()

        return result
    }

    private fun trackMissingRecording() {
        val exception = VoiceMessageException.FileException("No file to send")
        analyticsService.trackError(exception)
        Timber.e(exception)
    }

    private fun AnalyticsService.captureComposerEvent() =
        capture(
            Composer(
                inThread = messageComposerContext.composerMode.inThread,
                isEditing = messageComposerContext.composerMode.isEditing,
                isReply = messageComposerContext.composerMode.isReply,
                messageType = Composer.MessageType.VoiceMessage,
            )
        )
}

private fun VoiceRecorderState.finishedWaveform(): ImmutableList<Float> =
    (this as? VoiceRecorderState.Finished)
        ?.waveform
        .orEmpty()
        .toImmutableList()

/**
 * The time to display depending on the player state.
 *
 * Either the current position or total duration.
 */
private fun displayTime(
    playerState: VoiceMessageComposerPlayer.State,
    recording: VoiceRecorderState
): Duration = when {
    !playerState.isStopped ->
        playerState.currentPosition.milliseconds
    recording is VoiceRecorderState.Finished ->
        recording.duration
    else ->
        0.milliseconds
}

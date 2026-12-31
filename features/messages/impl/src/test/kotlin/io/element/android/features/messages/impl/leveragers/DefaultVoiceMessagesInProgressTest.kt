/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.features.messages.impl.leveragers

import android.net.Uri
import androidx.lifecycle.Lifecycle
import app.cash.turbine.TurbineTestContext
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.api.leveragers.FailedVoiceMessage
import io.element.android.features.messages.api.timeline.voicemessages.composer.VoiceMessageComposerEvent
import io.element.android.features.messages.api.timeline.voicemessages.composer.VoiceMessageComposerPresenter
import io.element.android.features.messages.api.timeline.voicemessages.composer.VoiceMessageComposerState
import io.element.android.features.messages.impl.voicemessages.composer.DefaultVoiceMessageComposerPresenter
import io.element.android.features.messages.impl.voicemessages.composer.VoiceMessageComposerPlayer
import io.element.android.features.messages.test.FakeMessageComposerContext
import io.element.android.libraries.audio.test.FakeAudioFocus
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_NAME
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_SESSION_ID_2
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.mediaplayer.test.FakeMediaPlayer
import io.element.android.libraries.mediaupload.api.MediaSender
import io.element.android.libraries.mediaupload.test.FakeMediaSender
import io.element.android.libraries.permissions.api.aPermissionsState
import io.element.android.libraries.permissions.test.FakePermissionsPresenter
import io.element.android.libraries.permissions.test.FakePermissionsPresenterFactory
import io.element.android.libraries.textcomposer.model.VoiceMessageRecorderEvent
import io.element.android.libraries.textcomposer.model.VoiceMessageState
import io.element.android.libraries.voicerecorder.api.VoiceRecorderState
import io.element.android.libraries.voicerecorder.test.FakeVoiceRecorder
import io.element.android.services.analytics.test.FakeAnalyticsService
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.test
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/** What becomes of a voice message when the person comes and goes. */
class DefaultVoiceMessagesInProgressTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private lateinit var testScope: TestScope
    private lateinit var latest: VoiceMessageComposerState
    private val sessionScope by lazy { CoroutineScope(StandardTestDispatcher(testScope.testScheduler)) }
    private val voiceMessagesInProgress by lazy { DefaultVoiceMessagesInProgress(testScope) }
    private val recorders = mutableListOf<FakeVoiceRecorder>()
    private val mediaSender = PendingMediaSender()

    @Test
    fun `a recorded voice message is found again when coming back to the room`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            record()
            leaveRoom()
        }
        createVoiceMessageComposerPresenter().visit {
            assertThat(lastState().preview().isSending).isFalse()
        }
    }

    @Test
    fun `a voice message being sent is found again, and can't be sent twice`() = runTest {
        val presenter = createVoiceMessageComposerPresenter()
        presenter.visit {
            record()
            lastState().eventSink(VoiceMessageComposerEvent.SendVoiceMessage)
            assertThat(lastState().preview().isSending).isTrue()
        }
        // Back from the room details
        presenter.visit {
            val state = lastState()
            assertThat(state.preview().isSending).isTrue()
            state.eventSink(VoiceMessageComposerEvent.SendVoiceMessage)
            advanceUntilIdle()
            assertThat(mediaSender.sendCount).isEqualTo(1)
            mediaSender.result.complete(Result.success(Unit))
            assertThat(lastState().voiceMessageState).isEqualTo(VoiceMessageState.Idle)
        }
    }

    @Test
    fun `a sending cancelled along the way can be tried again`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            recordAndSend()
            mediaSender.result.completeExceptionally(CancellationException("The timeline is gone"))
            assertThat(lastState().preview().isSending).isFalse()
            latest.eventSink(VoiceMessageComposerEvent.SendVoiceMessage)
            advanceUntilIdle()
            assertThat(mediaSender.sendCount).isEqualTo(2)
        }
    }

    @Test
    fun `leaving the room stops the microphone, even without any lifecycle event`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            lastState().eventSink(VoiceMessageComposerEvent.RecorderEvent(VoiceMessageRecorderEvent.Start))
            assertThat(lastState().voiceMessageState).isInstanceOf(VoiceMessageState.Recording::class.java)
        }
        assertThat(recorders.single().state.value).isInstanceOf(VoiceRecorderState.Finished::class.java)
    }

    @Test
    fun `a voice message deleted by hand does not come back`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            record()
            lastState().eventSink(VoiceMessageComposerEvent.DeleteVoiceMessage)
            leaveRoom()
        }
        createVoiceMessageComposerPresenter().visit {
            assertThat(lastState().voiceMessageState).isEqualTo(VoiceMessageState.Idle)
        }
    }

    @Test
    fun `a sending which succeeds once the room is left says nothing, and leaves nothing behind`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            recordAndSend()
            leaveRoom()
        }
        voiceMessagesInProgress.failureToReport(A_SESSION_ID).test {
            assertThat(awaitItem()).isNull()
            mediaSender.result.complete(Result.success(Unit))
            advanceUntilIdle()
            expectNoEvents()
        }
        createVoiceMessageComposerPresenter().visit {
            assertThat(lastState().voiceMessageState).isEqualTo(VoiceMessageState.Idle)
        }
    }

    @Test
    fun `a sending which fails once the room is left is reported once, and can be sent again from the room`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            recordAndSend()
            leaveRoom()
        }
        voiceMessagesInProgress.failureToReport(A_SESSION_ID).test {
            assertThat(awaitItem()).isNull()
            mediaSender.result.complete(Result.failure(Exception()))
            val failure = awaitItem()!!
            assertThat(failure).isEqualTo(FailedVoiceMessage(A_SESSION_ID, A_ROOM_ID, threadRootId = null, roomName = A_ROOM_NAME))
            voiceMessagesInProgress.onFailureReported(failure)
            assertThat(awaitItem()).isNull()
        }
        mediaSender.result = CompletableDeferred(Result.success(Unit))
        createVoiceMessageComposerPresenter().visit {
            val state = lastState()
            assertThat(state.preview().isSending).isFalse()
            assertThat(state.showSendFailureDialog).isFalse()
            state.eventSink(VoiceMessageComposerEvent.SendVoiceMessage)
            assertThat(lastState().voiceMessageState).isEqualTo(VoiceMessageState.Idle)
            assertThat(mediaSender.sendCount).isEqualTo(2)
        }
    }

    @Test
    fun `a sending which fails in the room is only told by the room`() = runTest {
        val presenter = createVoiceMessageComposerPresenter()
        voiceMessagesInProgress.failureToReport(A_SESSION_ID).test {
            presenter.visit {
                recordAndSend()
                mediaSender.result.complete(Result.failure(Exception()))
                val state = lastState()
                assertThat(state.showSendFailureDialog).isTrue()
                state.eventSink(VoiceMessageComposerEvent.DismissSendFailureDialog)
                assertThat(lastState().showSendFailureDialog).isFalse()
            }
            assertThat(awaitItem()).isNull()
            expectNoEvents()
        }
    }

    @Test
    fun `each room and each thread has its own voice message`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            record()
            leaveRoom()
        }
        listOf(
            createVoiceMessageComposerPresenter(timelineMode = Timeline.Mode.Thread(A_THREAD_ID)),
            createVoiceMessageComposerPresenter(roomId = A_ROOM_ID_2),
        ).forEach { presenter ->
            presenter.visit {
                val state = lastState()
                assertThat(state.voiceMessageState).isEqualTo(VoiceMessageState.Idle)
                record(from = state)
                lastState().eventSink(VoiceMessageComposerEvent.DeleteVoiceMessage)
                leaveRoom()
            }
        }
        createVoiceMessageComposerPresenter().visit {
            assertThat(lastState().preview().isSending).isFalse()
        }
    }

    @Test
    fun `a failure in a thread says which one`() = runTest {
        createVoiceMessageComposerPresenter(timelineMode = Timeline.Mode.Thread(A_THREAD_ID)).visit {
            recordAndSend()
            leaveRoom()
        }
        mediaSender.result.complete(Result.failure(Exception()))
        advanceUntilIdle()
        assertThat(voiceMessagesInProgress.failureToReport(A_SESSION_ID).first()?.threadRootId).isEqualTo(A_THREAD_ID)
        assertThat(voiceMessagesInProgress.failureToReport(A_SESSION_ID_2).first()).isNull()
    }

    @Test
    fun `signing out drops everything, and reports nothing`() = runTest {
        createVoiceMessageComposerPresenter().visit {
            recordAndSend()
            leaveRoom()
        }
        voiceMessagesInProgress.failureToReport(A_SESSION_ID).test {
            assertThat(awaitItem()).isNull()
            sessionScope.cancel()
            advanceUntilIdle()
            expectNoEvents()
        }
        assertThat(recorders.single().state.value).isEqualTo(VoiceRecorderState.Idle)
    }

    private class PendingMediaSender : MediaSender by FakeMediaSender() {
        var result = CompletableDeferred<Result<Unit>>()
        var sendCount = 0

        override suspend fun sendVoiceMessage(uri: Uri, mimeType: String, waveForm: List<Float>, inReplyToEventId: EventId?): Result<Unit> {
            sendCount++
            return result.await()
        }
    }

    /** Shows the composer for the duration of [block], and waits for what goes on once it's gone. */
    private suspend fun VoiceMessageComposerPresenter.visit(
        block: suspend TurbineTestContext<VoiceMessageComposerState>.() -> Unit,
    ) {
        test {
            block()
            cancelAndIgnoreRemainingEvents()
        }
        testScope.advanceUntilIdle()
    }

    private fun TurbineTestContext<VoiceMessageComposerState>.lastState(): VoiceMessageComposerState {
        testScope.advanceUntilIdle()
        return expectMostRecentItem().also { latest = it }
    }

    private fun VoiceMessageComposerState.preview() = voiceMessageState as VoiceMessageState.Preview

    private fun TurbineTestContext<VoiceMessageComposerState>.record(from: VoiceMessageComposerState = lastState()) {
        from.eventSink(VoiceMessageComposerEvent.RecorderEvent(VoiceMessageRecorderEvent.Start))
        lastState().eventSink(VoiceMessageComposerEvent.RecorderEvent(VoiceMessageRecorderEvent.Stop))
    }

    private fun TurbineTestContext<VoiceMessageComposerState>.recordAndSend() {
        record()
        lastState().eventSink(VoiceMessageComposerEvent.SendVoiceMessage)
        assertThat(lastState().preview().isSending).isTrue()
    }

    private fun TurbineTestContext<VoiceMessageComposerState>.leaveRoom() {
        testScope.advanceUntilIdle()
        latest.eventSink(VoiceMessageComposerEvent.LifecycleEvent(Lifecycle.Event.ON_PAUSE))
        latest.eventSink(VoiceMessageComposerEvent.LifecycleEvent(Lifecycle.Event.ON_DESTROY))
        testScope.advanceUntilIdle()
    }

    /** A new one each time the room is opened. */
    private fun TestScope.createVoiceMessageComposerPresenter(
        roomId: RoomId = A_ROOM_ID,
        timelineMode: Timeline.Mode = Timeline.Mode.Live,
    ): VoiceMessageComposerPresenter {
        testScope = this
        return DefaultVoiceMessageComposerPresenter(
            sessionCoroutineScope = sessionScope,
            timelineMode = timelineMode,
            room = FakeJoinedRoom(baseRoom = FakeBaseRoom(roomId = roomId, initialRoomInfo = aRoomInfo(name = A_ROOM_NAME))),
            voiceMessagesInProgress = voiceMessagesInProgress,
            voiceRecorderProvider = ::aRecorder,
            analyticsService = FakeAnalyticsService(),
            audioFocus = FakeAudioFocus(requestAudioFocusResult = { _, _ -> }, releaseAudioFocusResult = { }),
            mediaSenderFactory = { mediaSender },
            player = VoiceMessageComposerPlayer(FakeMediaPlayer(), sessionScope),
            messageComposerContext = FakeMessageComposerContext(),
            permissionsPresenterFactory = FakePermissionsPresenterFactory(
                FakePermissionsPresenter(aPermissionsState(showDialog = false, permissionGranted = true))
            ),
        )
    }

    private fun aRecorder() = FakeVoiceRecorder(
        recordingDuration = 1.seconds,
        startRecordResult = { },
        stopRecordResult = { },
        deleteRecordingResult = { },
    ).also(recorders::add)
}

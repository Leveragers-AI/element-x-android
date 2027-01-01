/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voicerecorder.impl

import android.media.AudioFormat
import android.media.MediaRecorder
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.appconfig.VoiceMessageConfig
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.voicerecorder.api.VoiceRecorderState
import io.element.android.libraries.voicerecorder.impl.audio.Audio
import io.element.android.libraries.voicerecorder.impl.audio.AudioConfig
import io.element.android.libraries.voicerecorder.impl.audio.FakeAudioFileJoiner
import io.element.android.libraries.voicerecorder.impl.audio.FakeAudioLevelCalculator
import io.element.android.libraries.voicerecorder.impl.audio.FakeAudioReaderFactory
import io.element.android.libraries.voicerecorder.impl.audio.FakeEncoder
import io.element.android.libraries.voicerecorder.impl.audio.SampleRate
import io.element.android.libraries.voicerecorder.impl.di.VoiceRecorderBindingContainer
import io.element.android.libraries.voicerecorder.impl.file.FakeFileSystem
import io.element.android.libraries.voicerecorder.impl.file.FakeVoiceFileManager
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class DefaultVoiceRecorderTest {
    private val fakeFileSystem = FakeFileSystem()
    private val audioFileJoiner = FakeAudioFileJoiner(fakeFileSystem)
    private val audioReaderFactory = FakeAudioReaderFactory(audio = AUDIO)

    @Test
    fun `it emits the initial state`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)
        }
    }

    @Test
    fun `when recording, it emits the recording state`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)

            voiceRecorder.startRecord()
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(1.seconds, listOf(1.0f)))
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(1.seconds, emptyList()))
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(2.seconds, listOf(1.0f, 1.0f)))
        }
    }

    @Test
    fun `when the recording reaches 30 minutes, it stops, and can't be resumed`() = runTest {
        val untilLimit = VoiceMessageConfig.maxVoiceMessageDuration - 1.seconds
        audioReaderFactory.audio = listOf(anAudio(untilLimit), anAudio(1.seconds), anAudio(1.seconds))
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)

            voiceRecorder.startRecord()
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(untilLimit, listOf(1.0f)))
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(VoiceMessageConfig.maxVoiceMessageDuration, listOf(1.0f, 1.0f)))
            assertThat(awaitItem()).isEqualTo(aFinishedState(duration = VoiceMessageConfig.maxVoiceMessageDuration))

            voiceRecorder.startRecord()
            expectNoEvents()
        }
    }

    @Test
    fun `when stopped, it provides a file and duration`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)

            voiceRecorder.startRecord()
            skipItems(3)
            voiceRecorder.stopRecord()
            assertThat(awaitItem()).isEqualTo(aFinishedState(duration = 2.seconds))
            assertThat(fakeFileSystem.files).containsExactly(File(FILE_PATH), ENCODED_DATA)
        }
    }

    @Test
    fun `when stopped again, the recording keeps its duration`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            voiceRecorder.startRecord()
            skipItems(4)
            voiceRecorder.stopRecord()
            assertThat(awaitItem()).isEqualTo(aFinishedState(duration = 2.seconds))

            voiceRecorder.stopRecord()
            expectNoEvents()
        }
    }

    @Test
    fun `when startRecord is called twice, the second call is ignored`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)

            voiceRecorder.startRecord()
            voiceRecorder.startRecord()
            assertThat(audioReaderFactory.createdCount).isEqualTo(1)

            skipItems(3)
            voiceRecorder.stopRecord()
            assertThat(awaitItem()).isEqualTo(aFinishedState(duration = 2.seconds))
            expectNoEvents()
        }
    }

    @Test
    fun `when resumed, the recording goes on, and all of it is in one file`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            voiceRecorder.startRecord()
            skipItems(4)
            voiceRecorder.stopRecord()
            val firstPause = awaitItem() as VoiceRecorderState.Finished

            voiceRecorder.startRecord()
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(2.seconds, listOf(1.0f, 1.0f)))
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(3.seconds, listOf(1.0f, 1.0f, 1.0f)))
            skipItems(2)
            voiceRecorder.stopRecord()
            val secondPause = awaitItem() as VoiceRecorderState.Finished
            assertThat(secondPause.duration).isEqualTo(4.seconds)
            assertThat(fakeFileSystem.files[secondPause.file]).isEqualTo(ENCODED_DATA.repeat(2))

            voiceRecorder.startRecord()
            skipItems(4)
            voiceRecorder.stopRecord()
            val thirdPause = awaitItem() as VoiceRecorderState.Finished
            assertThat(thirdPause.duration).isEqualTo(6.seconds)
            assertThat(fakeFileSystem.files[thirdPause.file]).isEqualTo(ENCODED_DATA.repeat(3))

            // The player knows a recording by its path
            assertThat(setOf(firstPause.file, secondPause.file, thirdPause.file)).hasSize(3)
            // The parts, and the last file only
            assertThat(fakeFileSystem.files).hasSize(4)

            voiceRecorder.deleteRecording()
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)
            assertThat(fakeFileSystem.files).isEmpty()

            voiceRecorder.startRecord()
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Recording(1.seconds, listOf(1.0f)))
        }
    }

    @Test
    fun `when nothing is heard after resuming, the recording stays as it was`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            voiceRecorder.startRecord()
            skipItems(4)
            voiceRecorder.stopRecord()
            val recording = awaitItem()

            audioReaderFactory.audio = emptyList()
            voiceRecorder.startRecord()
            assertThat(awaitItem()).isInstanceOf(VoiceRecorderState.Recording::class.java)
            voiceRecorder.stopRecord()
            assertThat(awaitItem()).isEqualTo(recording)
            assertThat(fakeFileSystem.files.keys).containsExactly(File(FILE_PATH))
        }
    }

    @Test
    fun `when the parts can't be joined, what was recorded before the pause is kept`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            voiceRecorder.startRecord()
            skipItems(4)
            voiceRecorder.stopRecord()
            val recording = awaitItem()

            audioFileJoiner.isFailing = true
            voiceRecorder.startRecord()
            skipItems(4)
            voiceRecorder.stopRecord()
            assertThat(awaitItem()).isEqualTo(recording)
            assertThat(fakeFileSystem.files).containsExactly(File(FILE_PATH), ENCODED_DATA)
        }
    }

    @Test
    fun `when cancelled after a pause, it deletes everything`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            voiceRecorder.startRecord()
            skipItems(4)
            voiceRecorder.stopRecord()
            voiceRecorder.startRecord()
            skipItems(5)
            voiceRecorder.stopRecord(cancelled = true)
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)
            assertThat(fakeFileSystem.files).isEmpty()
        }
    }

    @Test
    fun `when cancelled, it deletes the file`() = runTest {
        val voiceRecorder = createDefaultVoiceRecorder()
        voiceRecorder.state.test {
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)

            voiceRecorder.startRecord()
            skipItems(3)
            voiceRecorder.stopRecord(cancelled = true)
            assertThat(awaitItem()).isEqualTo(VoiceRecorderState.Idle)
            assertThat(fakeFileSystem.files[File(FILE_PATH)]).isNull()
        }
    }

    private fun TestScope.createDefaultVoiceRecorder(): DefaultVoiceRecorder {
        val fileConfig = VoiceRecorderBindingContainer.providesVoiceFileConfig()
        return DefaultVoiceRecorder(
            dispatchers = testCoroutineDispatchers(),
            audioReaderFactory = audioReaderFactory,
            encoder = FakeEncoder(fakeFileSystem),
            audioFileJoiner = audioFileJoiner,
            config = AudioConfig(
                format = audioFormat,
                // 24 kbps
                bitRate = 24_000,
                sampleRate = SampleRate,
                source = MediaRecorder.AudioSource.MIC,
            ),
            fileConfig = fileConfig,
            fileManager = FakeVoiceFileManager(fakeFileSystem, fileConfig, FILE_ID),
            audioLevelCalculator = FakeAudioLevelCalculator(),
            sessionCoroutineScope = backgroundScope,
        )
    }

    companion object {
        const val FILE_ID: String = "recording"
        const val FILE_PATH = "voice_recordings/$FILE_ID.ogg"
        private lateinit var audioFormat: AudioFormat

        // FakeEncoder doesn't actually encode, it just writes the data to the file
        private const val ENCODED_DATA = "[32767, 32767, 32767][32767, 32767, 32767]"
        private const val MAX_AMP = Short.MAX_VALUE
        private val AUDIO = listOf(
            anAudio(1.seconds),
            Audio.Error(-1),
            anAudio(1.seconds),
        )

        private fun anAudio(duration: Duration) = Audio.Data(
            readSize = (duration.inWholeSeconds * SampleRate.HZ).toInt(),
            // The start of it is enough
            buffer = shortArrayOf(MAX_AMP, MAX_AMP, MAX_AMP),
        )

        private fun aFinishedState(duration: Duration) = VoiceRecorderState.Finished(
            file = File(FILE_PATH),
            mimeType = MimeTypes.Ogg,
            waveform = List(100) { 1f },
            duration = duration,
        )

        @BeforeClass
        @JvmStatic
        fun initAudioFormat() {
            audioFormat = mockk()
        }
    }
}

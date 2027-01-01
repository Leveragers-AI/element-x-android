/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voicerecorder.impl

import android.Manifest
import androidx.annotation.RequiresPermission
import dev.zacsweers.metro.ContributesBinding
import io.element.android.appconfig.VoiceMessageConfig
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.coroutine.childScope
import io.element.android.libraries.di.RoomScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.voicerecorder.api.VoiceRecorder
import io.element.android.libraries.voicerecorder.api.VoiceRecorderState
import io.element.android.libraries.voicerecorder.impl.audio.Audio
import io.element.android.libraries.voicerecorder.impl.audio.AudioConfig
import io.element.android.libraries.voicerecorder.impl.audio.AudioFileJoiner
import io.element.android.libraries.voicerecorder.impl.audio.AudioLevelCalculator
import io.element.android.libraries.voicerecorder.impl.audio.AudioReader
import io.element.android.libraries.voicerecorder.impl.audio.Encoder
import io.element.android.libraries.voicerecorder.impl.audio.resample
import io.element.android.libraries.voicerecorder.impl.file.VoiceFileConfig
import io.element.android.libraries.voicerecorder.impl.file.VoiceFileManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@ContributesBinding(RoomScope::class)
class DefaultVoiceRecorder(
    private val dispatchers: CoroutineDispatchers,
    private val audioReaderFactory: AudioReader.Factory,
    private val encoder: Encoder,
    private val audioFileJoiner: AudioFileJoiner,
    private val fileManager: VoiceFileManager,
    private val config: AudioConfig,
    private val fileConfig: VoiceFileConfig,
    private val audioLevelCalculator: AudioLevelCalculator,
    @SessionCoroutineScope
    sessionCoroutineScope: CoroutineScope,
) : VoiceRecorder {
    private val voiceCoroutineScope by lazy {
        sessionCoroutineScope.childScope(dispatchers.io, "VoiceRecorder-${UUID.randomUUID()}")
    }

    /** Leveragers: a file which is closed can't go on, so each recording until a pause has its own. */
    private val parts = mutableListOf<File>()

    /** The whole recording: its only part, or all of them joined. */
    private var outputFile: File? = null
    private var audioReader: AudioReader? = null
    private var recordingJob: Job? = null

    // Leveragers: the sound is what is counted, not the time spent, as pauses don't count.
    private var recordedSamples = 0L
    private var samplesBeforePart = 0L
    private var levelsBeforePart = 0
    private val recordedDuration: Duration
        get() = (recordedSamples * 1_000 / config.sampleRate.HZ).milliseconds

    // List of Float between 0 and 1 representing the audio levels
    private val levels: MutableList<Float> = mutableListOf()
    private val lock = Mutex()

    private val _state = MutableStateFlow<VoiceRecorderState>(VoiceRecorderState.Idle)
    override val state: StateFlow<VoiceRecorderState> = _state

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    override suspend fun startRecord() = lock.withLock {
        if (recordingJob != null) {
            Timber.w("Voice recorder is already recording, ignoring this start")
            return@withLock
        }
        if (recordedDuration >= VoiceMessageConfig.maxVoiceMessageDuration) {
            Timber.w("Voice message time limit reached, ignoring this start")
            return@withLock
        }

        Timber.i("Voice recorder started recording")
        val audioRecorder = audioReaderFactory.create(config, dispatchers).also { audioReader = it }

        parts += fileManager.createFile()
            .also(encoder::init)
        samplesBeforePart = recordedSamples
        levelsBeforePart = levels.size

        if (state.value is VoiceRecorderState.Finished) {
            // At once: what was recorded before the pause isn't the whole recording any more.
            _state.emit(VoiceRecorderState.Recording(recordedDuration, levels.toList()))
        }

        recordingJob = voiceCoroutineScope.launch {
            audioRecorder.record { audio ->
                yield()

                if (recordedDuration >= VoiceMessageConfig.maxVoiceMessageDuration) {
                    Timber.w("Voice message time limit reached")
                    // Not from here: it waits for this job to end.
                    voiceCoroutineScope.launch { stopRecord() }
                    awaitCancellation()
                }

                when (audio) {
                    is Audio.Data -> {
                        val audioLevel = audioLevelCalculator.calculateAudioLevel(audio.buffer)

                        encoder.encode(audio.buffer, audio.readSize)
                        recordedSamples += audio.readSize
                        levels.add(audioLevel)
                        _state.emit(VoiceRecorderState.Recording(recordedDuration, levels.toList()))
                    }
                    is Audio.Error -> {
                        Timber.e("Voice message error: code=${audio.audioRecordErrorCode}")
                        _state.emit(VoiceRecorderState.Recording(recordedDuration, emptyList()))
                    }
                }
            }
        }
    }

    /**
     * Stop the current recording, which [startRecord] resumes.
     *
     * Call [deleteRecording] to delete any recorded audio.
     */
    override suspend fun stopRecord(
        cancelled: Boolean
    ) = withContext(NonCancellable) {
        // Leveragers: not cancellable, as the screen may be left in the middle.
        lock.withLock {
            val wasRecording = recordingJob != null
            stopReading()
            when {
                cancelled -> delete()
                // Already stopped: keep the recording as it is, its duration included.
                !wasRecording -> Unit
                else -> {
                    closePart()
                    _state.emit(finishedState())
                }
            }
        }
    }

    /**
     * Stop the current recording and delete the output file.
     */
    override suspend fun deleteRecording() = lock.withLock {
        stopReading()
        delete()
    }

    private suspend fun stopReading() {
        recordingJob?.let { job ->
            job.cancel()
            // The encoder must not be closed while it is still being given some sound.
            withTimeoutOrNull(1.seconds) { job.join() }
            Timber.i("Voice recorder stopped recording")
        }
        recordingJob = null

        audioReader?.stop()
        audioReader = null
        encoder.release()
    }

    private suspend fun delete() {
        val files = parts + listOfNotNull(outputFile)
        files.distinct().forEach(fileManager::deleteFile)
        if (files.isNotEmpty()) {
            Timber.i("Voice recorder deleted recording")
        }
        parts.clear()
        outputFile = null
        levels.clear()
        recordedSamples = 0
        _state.emit(VoiceRecorderState.Idle)
    }

    /** Leveragers: a new file each time, as the player knows a recording by its path. */
    private suspend fun closePart() {
        if (recordedSamples == samplesBeforePart) {
            dropPart()
            return
        }

        val previousFile = outputFile
        if (parts.size == 1) {
            outputFile = parts.single()
            return
        }
        val joinedFile = fileManager.createFile()
        try {
            withContext(dispatchers.io) { audioFileJoiner.join(parts, joinedFile) }
            outputFile = joinedFile
            previousFile?.takeIf { it !in parts }?.let(fileManager::deleteFile)
        } catch (e: IOException) {
            Timber.e(e, "Voice recorder could not join the parts of the recording")
            fileManager.deleteFile(joinedFile)
            // What is shown is what would be sent.
            dropPart()
        }
    }

    private fun dropPart() {
        parts.removeLastOrNull()?.let(fileManager::deleteFile)
        recordedSamples = samplesBeforePart
        levels.subList(levelsBeforePart, levels.size).clear()
    }

    private fun finishedState(): VoiceRecorderState = when (val file = outputFile) {
        null -> VoiceRecorderState.Idle
        else -> VoiceRecorderState.Finished(
            file = file,
            mimeType = fileConfig.mimeType,
            waveform = levels.resample(100),
            duration = recordedDuration,
        )
    }
}

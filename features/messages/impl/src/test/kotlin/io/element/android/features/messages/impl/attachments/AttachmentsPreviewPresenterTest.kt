/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.features.messages.impl.attachments

import android.net.Uri
import androidx.core.net.toUri
import app.cash.turbine.TurbineTestContext
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.attachments.preview.AttachmentsPreviewEvent
import io.element.android.features.messages.impl.attachments.preview.AttachmentsPreviewPresenter
import io.element.android.features.messages.impl.attachments.preview.AttachmentsPreviewState
import io.element.android.features.messages.impl.attachments.preview.OnDoneListener
import io.element.android.features.messages.impl.attachments.preview.SendActionState
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEditor
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEdits
import io.element.android.features.messages.impl.attachments.preview.imageeditor.EditedLocalMedia
import io.element.android.features.messages.impl.attachments.preview.imageeditor.NormalizedCropRect
import io.element.android.features.messages.impl.attachments.preview.imageeditor.assertIsSimilarTo
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorState
import io.element.android.features.messages.impl.attachments.video.VideoCompressionPresetSelector
import io.element.android.features.messages.impl.attachments.video.VideoUploadEstimation
import io.element.android.features.messages.impl.draft.ComposerDraftService
import io.element.android.features.messages.impl.draft.FakeComposerDraftService
import io.element.android.features.messages.impl.fixtures.aMediaAttachment
import io.element.android.features.messages.impl.leveragers.UnsentCaption
import io.element.android.features.messages.test.FakeMessageComposerContext
import io.element.android.features.messages.test.attachments.video.FakeMediaOptimizationSelectorPresenterFactory
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.androidutils.file.TempDirectory
import io.element.android.libraries.androidutils.file.TemporaryUriDeleter
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.media.AudioInfo
import io.element.android.libraries.matrix.api.media.FileInfo
import io.element.android.libraries.matrix.api.media.GalleryItemInfo
import io.element.android.libraries.matrix.api.media.ImageInfo
import io.element.android.libraries.matrix.api.media.MediaUploadHandler
import io.element.android.libraries.matrix.api.media.VideoInfo
import io.element.android.libraries.matrix.api.permalink.MentionLinkBuilder
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.A_CAPTION
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.media.FakeMediaUploadHandler
import io.element.android.libraries.matrix.test.permalink.FakeMentionLinkBuilder
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.timeline.FakeTimeline
import io.element.android.libraries.mediapickers.api.PickerProvider
import io.element.android.libraries.mediapickers.test.FakePickerProvider
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfig
import io.element.android.libraries.mediaupload.api.MediaPreProcessor
import io.element.android.libraries.mediaupload.api.MediaSenderFactory
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaupload.impl.DefaultMediaSender
import io.element.android.libraries.mediaupload.test.FakeMediaOptimizationConfigProvider
import io.element.android.libraries.mediaupload.test.FakeMediaPreProcessor
import io.element.android.libraries.mediaviewer.api.aVideoMediaInfo
import io.element.android.libraries.mediaviewer.api.anApkMediaInfo
import io.element.android.libraries.mediaviewer.api.anImageMediaInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.mediaviewer.test.FakeLocalMediaFactory
import io.element.android.libraries.mediaviewer.test.viewer.aLocalMedia
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.permissions.api.aPermissionsState
import io.element.android.libraries.permissions.test.FakePermissionsPresenter
import io.element.android.libraries.permissions.test.FakePermissionsPresenterFactory
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.awaitLastSequentialItem
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.fake.FakeTemporaryUriDeleter
import io.element.android.tests.testutils.lambda.any
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.io.path.createTempFile
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class AttachmentsPreviewPresenterTest : RobolectricTest() {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @get:Rule
    val warmUpRule = WarmUpRule()

    private val mockMediaUrl: Uri = mockk("localMediaUri") {
        every { path } returns "/path/to/media"
    }

    @Test
    fun `present - initial state`() = runTest {
        createAttachmentsPreviewPresenter().test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
        }
    }

    @Test
    fun `present - send media success scenario`() = runTest {
        val sendFileResult =
            lambdaRecorder<File, FileInfo, String?, String?, EventId?, Result<FakeMediaUploadHandler>> { _, _, _, _, _ ->
                Result.success(FakeMediaUploadHandler())
            }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendFileLambda = sendFileResult
            },
        )
        val onDoneListener = lambdaRecorder<Unit> { }
        val mediaPreProcessor = FakeMediaPreProcessor()
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = mediaPreProcessor,
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = true))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.ReadyToUpload(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Uploading(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            sendFileResult.assertions().isCalledOnce()
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - send media after pre-processing success scenario`() = runTest {
        val sendFileResult =
            lambdaRecorder<File, FileInfo, String?, String?, EventId?, Result<FakeMediaUploadHandler>> { _, _, _, _, _ ->
                Result.success(FakeMediaUploadHandler())
            }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendFileLambda = sendFileResult
            },
        )
        val onDoneListener = lambdaRecorder<Unit> { }
        val processLatch = CompletableDeferred<Unit>()
        val mediaPreProcessor = FakeMediaPreProcessor(processLatch)
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = mediaPreProcessor,
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            // Pre-processing finishes
            processLatch.complete(Unit)
            advanceUntilIdle()
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.ReadyToUpload(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Uploading(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            sendFileResult.assertions().isCalledOnce()
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - send media before pre-processing success scenario`() = runTest {
        val sendFileResult =
            lambdaRecorder<File, FileInfo, String?, String?, EventId?, Result<FakeMediaUploadHandler>> { _, _, _, _, _ ->
                Result.success(FakeMediaUploadHandler())
            }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendFileLambda = sendFileResult
            },
        )
        val onDoneListener = lambdaRecorder<Unit> { }
        val processLatch = CompletableDeferred<Unit>()
        val mediaPreProcessor = FakeMediaPreProcessor(processLatch)
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = mediaPreProcessor,
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            // Pre-processing finishes
            processLatch.complete(Unit)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = true))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.ReadyToUpload(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Uploading(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            sendFileResult.assertions().isCalledOnce()
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - send media with pre-processing failure after user sends media`() = runTest {
        val room = FakeJoinedRoom()
        val onDoneListener = lambdaRecorder<Unit> { }
        val processLatch = CompletableDeferred<Unit>()
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = FakeMediaPreProcessor().apply {
                givenResult(Result.failure(Exception()))
            },
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            // Pre-processing finishes
            processLatch.complete(Unit)
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Failure::class.java)
        }
    }

    @Test
    fun `present - send media with pre-processing failure before user sends media`() = runTest {
        val room = FakeJoinedRoom()
        val onDoneListener = lambdaRecorder<Unit> { }
        val processLatch = CompletableDeferred<Unit>()
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = FakeMediaPreProcessor().apply {
                givenResult(Result.failure(Exception()))
            },
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            // Pre-processing finishes
            processLatch.complete(Unit)
            advanceUntilIdle()
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Failure::class.java)
        }
    }

    @Test
    fun `present - pre-processing leaves the source alone, the editors still read it`() = runTest {
        val source = File.createTempFile("source", ".jpg").apply { writeText("original bytes") }
        val deleteCallback = lambdaRecorder<Uri?, Unit> {}
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(aMediaAttachment(aLocalMedia(uri = source.toUri()))),
            mediaPreProcessor = FakeMediaPreProcessor(),
            temporaryUriDeleter = FakeTemporaryUriDeleter(deleteCallback),
        )
        presenter.test {
            skipItems(1)
            awaitItem()
            advanceUntilIdle()

            // This is the bug: pre-processing used to consume the source, and the editors
            // then opened on a file that was no longer there.
            assertThat(source.exists()).isTrue()
            assertThat(source.readText()).isEqualTo("original bytes")
            deleteCallback.assertions().isNeverCalled()
            cancelAndIgnoreRemainingEvents()
        }
        source.delete()
    }

    @Test
    fun `present - the source is released once it has been sent`() = runTest {
        val deleteCallback = lambdaRecorder<Uri?, Unit> {}
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ -> Result.success(FakeMediaUploadHandler()) }
                }
            ),
            mediaPreProcessor = FakeMediaPreProcessor(),
            temporaryUriDeleter = FakeTemporaryUriDeleter(deleteCallback),
            onDoneListener = { },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.ReadyToUpload::class.java)
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.Uploading::class.java)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            advanceUntilIdle()

            // Nothing deletes it during pre-processing, so the preview must once it is sent.
            deleteCallback.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - resetting the edits goes back to the source, not the deleted export`() = runTest {
        val source = File.createTempFile("source", ".jpg").apply { writeText("original bytes") }
        val editedFile = File.createTempFile("edited", ".jpg").apply { writeText("edited bytes") }
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(aMediaAttachment(aLocalMedia(uri = source.toUri()))),
            attachmentImageEditor = FakeAttachmentImageEditor { _ ->
                Result.success(
                    EditedLocalMedia(
                        localMedia = aLocalMedia(uri = editedFile.toUri()),
                        file = editedFile,
                    )
                )
            },
        )
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()

            // Rotate and validate: the attachment now points at the exported file.
            editorState.eventSink(AttachmentsPreviewEvent.RotateImageToTheLeft)
            val rotated = consumeItemsUntilPredicate { it.imageEditorState?.edits?.hasChanges == true }.last()
            rotated.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            val applied = consumeItemsUntilPredicate { !it.isApplyingImageEdits && it.imageEditorState == null }.last()

            // Reopen, reset, validate: the export is deleted, so it must not be pointed at.
            applied.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val reopened = consumeItemsUntilPredicate { it.imageEditorState != null }.last()
            reopened.eventSink(AttachmentsPreviewEvent.ResetImageEdits)
            val afterReset = consumeItemsUntilPredicate { it.imageEditorState?.edits?.hasChanges == false }.last()
            afterReset.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            val finalState = consumeItemsUntilPredicate { it.imageEditorState == null }.last()

            val shown = (finalState.attachments.first() as Attachment.Media).localMedia.uri
            assertThat(shown).isEqualTo(source.toUri())
            assertThat(editedFile.exists()).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
        source.delete()
    }

    @Test
    fun `present - leaving the screen while the upload runs leaves its files alone`() = runTest {
        val uploadStarted = CompletableDeferred<Unit>()
        val finishUpload = CompletableDeferred<Result<Unit>>()
        var preparedFile: File? = null
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ ->
                        Result.success(
                            object : MediaUploadHandler {
                                override suspend fun await(): Result<Unit> {
                                    uploadStarted.complete(Unit)
                                    return finishUpload.await()
                                }

                                override fun cancel() = Unit
                            }
                        )
                    }
                }
            ),
            mediaPreProcessor = aFilePreProcessor { preparedFile = it },
            onDoneListener = { },
        )
        presenter.test {
            skipItems(1)
            awaitItem().eventSink(AttachmentsPreviewEvent.SendAttachment)
            consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.Uploading }
            uploadStarted.await()
            assertThat(preparedFile?.exists()).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
        advanceUntilIdle()

        // The screen is gone, the upload is not: cancelling does not stop it reading these files.
        assertThat(preparedFile?.exists()).isTrue()
        finishUpload.complete(Result.success(Unit))
    }

    @Test
    fun `present - leaving the screen releases its temporary files`() = runTest {
        var preparedFile: File? = null
        val presenter = createAttachmentsPreviewPresenter(
            mediaPreProcessor = aFilePreProcessor { preparedFile = it },
            onDoneListener = { },
        )
        presenter.test {
            consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }
            assertThat(preparedFile?.exists()).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
        advanceUntilIdle()

        assertThat(preparedFile?.exists()).isFalse()
    }

    @Test
    fun `present - leaving the screen releases an edited image`() = runTest {
        var editedFile: File? = null
        val presenter = createAttachmentsPreviewPresenter(
            displayMediaQualitySelectorViews = true,
            onDoneListener = OnDoneListener {},
            attachmentImageEditor = FakeAttachmentImageEditor { into ->
                val file = into.newFile(extension = "jpeg").apply { writeText("edited") }
                editedFile = file
                Result.success(
                    EditedLocalMedia(
                        localMedia = aLocalMedia(uri = file.toUri()),
                        file = file,
                    )
                )
            },
        )
        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()

            // Applying no edits goes back to the source instead of exporting, so crop first.
            editorState.eventSink(
                AttachmentsPreviewEvent.UpdateImageCropRect(NormalizedCropRect(left = 0.1f, top = 0.1f, right = 0.9f, bottom = 0.9f))
            )
            awaitItem().eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            consumeItemsUntilPredicate { !it.isApplyingImageEdits && it.imageEditorState == null }.last()

            // In the screen's own directory, so leaving releases it with everything else.
            assertThat(editedFile?.exists()).isTrue()
            assertThat(editedFile?.canonicalPath).startsWith(temporaryFolder.root.canonicalPath)
            cancelAndIgnoreRemainingEvents()
        }
        advanceUntilIdle()

        assertThat(editedFile?.exists()).isFalse()
    }

    @Test
    fun `present - each attachment is prepared in a directory of its own`() = runTest {
        val files = mutableListOf<File>()
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(
                aMediaAttachment(aLocalMedia(uri = mockMediaUrl)),
                aMediaAttachment(aLocalMedia(uri = mockMediaUrl)),
            ),
            // Both are written under the same name, so only separate directories keep them apart.
            mediaPreProcessor = aFilePreProcessor { files += it },
            onDoneListener = { },
        )
        presenter.test {
            consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }

            assertThat(files).hasSize(2)
            assertThat(files[0].path).isNotEqualTo(files[1].path)
            assertThat(files.map { it.exists() }).containsExactly(true, true)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - sending a gallery reports that it is uploading`() = runTest {
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(
                aMediaAttachment(aLocalMedia(uri = mockMediaUrl)),
                aMediaAttachment(aLocalMedia(uri = mockMediaUrl)),
            ),
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendGalleryLambda = { _, _, _, _ -> Result.success(FakeMediaUploadHandler()) }
                }
            ),
            onDoneListener = { },
        )
        presenter.test {
            skipItems(1)
            awaitItem().eventSink(AttachmentsPreviewEvent.SendAttachment)

            // Without it the screen stays interactive, and Back would delete the files being uploaded.
            val states = consumeItemsUntilPredicate { it.sendActionState == SendActionState.Done }
            assertThat(states.any { it.sendActionState is SendActionState.Sending.Uploading }).isTrue()
        }
    }

    @Test
    fun `present - cancel scenario`() = runTest {
        val onDoneListener = lambdaRecorder<Unit> { }
        val deleteCallback = lambdaRecorder<Uri?, Unit> {}
        val mediaPreProcessor = FakeMediaPreProcessor()
        val presenter = createAttachmentsPreviewPresenter(
            mediaPreProcessor = mediaPreProcessor,
            temporaryUriDeleter = FakeTemporaryUriDeleter(deleteCallback),
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            initialState.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            deleteCallback.assertions().isCalledOnce()
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - closing the screen gives the caption back above what is written, only once`() = runTest {
        val onDoneListener = lambdaRecorder<Unit> { }
        val drafts = FakeDrafts(null to "written")
        val presenter = createAttachmentsPreviewPresenter(
            draftService = drafts.service,
            // The composer reads its draft when it is back on screen
            onDoneListener = {
                assertThat(drafts.texts).containsExactly(null, "$A_CAPTION\nwritten")
                onDoneListener()
            },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }.last()
            state.textEditorState.setMarkdown(A_CAPTION)
            state.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            state.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            advanceUntilIdle()
            state.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            advanceUntilIdle()
            onDoneListener.assertions().isCalledOnce()
            assertThat(drafts.texts).containsExactly(null, "$A_CAPTION\nwritten")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - closing the screen of a thread gives the caption back to the thread`() = runTest {
        val drafts = FakeDrafts(null to "written")
        val presenter = createAttachmentsPreviewPresenter(
            timelineMode = Timeline.Mode.Thread(A_THREAD_ID),
            draftService = drafts.service,
            onDoneListener = { },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }.last()
            state.textEditorState.setMarkdown(A_CAPTION)
            state.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            advanceUntilIdle()
            assertThat(drafts.texts).containsExactly(null, "written", A_THREAD_ID, A_CAPTION)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - closing the screen after a failed sending gives the caption back once`() = runTest {
        val drafts = FakeDrafts()
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ -> Result.failure(IllegalStateException("failed")) }
                }
            ),
            draftService = drafts.service,
            onDoneListener = { },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }.last()
            state.textEditorState.setMarkdown(A_CAPTION)
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            consumeItemsUntilPredicate { it.sendActionState is SendActionState.Failure }
            // The text is still in the screen
            assertThat(drafts.texts).isEmpty()
            state.eventSink(AttachmentsPreviewEvent.CancelAndClearSendState)
            consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }
            state.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            advanceUntilIdle()
            assertThat(drafts.texts).containsExactly(null, A_CAPTION)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a sent caption does not go back to the composer`() = runTest {
        val drafts = FakeDrafts()
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ -> Result.success(FakeMediaUploadHandler()) }
                }
            ),
            draftService = drafts.service,
            onDoneListener = { },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }.last()
            state.textEditorState.setMarkdown(A_CAPTION)
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            consumeItemsUntilPredicate { it.sendActionState is SendActionState.Done }
            // Back, while the screen is closing
            state.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            advanceUntilIdle()
            assertThat(drafts.texts).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - cancel stops the upload, then send sends a single file`() = runTest {
        val onDoneListener = lambdaRecorder<Unit> { }
        val uploads = mutableListOf<ControlledUpload>()
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ -> Result.success(ControlledUpload().also { uploads += it }) }
                }
            ),
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }.last()
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            advanceUntilIdle()
            state.eventSink(AttachmentsPreviewEvent.CancelAndClearSendState)
            advanceUntilIdle()
            assertThat(uploads.single().isCancelled).isTrue()
            assertThat(expectMostRecentItem().sendActionState).isInstanceOf(SendActionState.Sending.ReadyToUpload::class.java)

            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            advanceUntilIdle()
            uploads.forEach { it.finish.complete(Unit) }
            advanceUntilIdle()
            assertThat(uploads.count { it.isSent }).isEqualTo(1)
            assertThat(expectMostRecentItem().sendActionState).isEqualTo(SendActionState.Done)
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - retry after a failed preparation sends a single file, each time it is needed`() = runTest {
        val uploads = mutableListOf<ControlledUpload>()
        val mediaPreProcessor = FakeMediaPreProcessor().apply { givenResult(Result.failure(AN_EXCEPTION)) }
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ -> Result.success(ControlledUpload().also { uploads += it }) }
                }
            ),
            mediaPreProcessor = mediaPreProcessor,
            onDoneListener = { },
        )
        presenter.test {
            val state = awaitItem()
            // The preparation fails before the sending, then at each attempt.
            repeat(3) {
                state.eventSink(AttachmentsPreviewEvent.SendAttachment)
                advanceUntilIdle()
                assertThat(expectMostRecentItem().sendActionState).isInstanceOf(SendActionState.Failure::class.java)
            }
            mediaPreProcessor.givenResult(Result.success(mediaUploadInfo))
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            advanceUntilIdle()
            uploads.single().finish.complete(Unit)
            advanceUntilIdle()
            assertThat(uploads.single().isSent).isTrue()
            assertThat(expectMostRecentItem().sendActionState).isEqualTo(SendActionState.Done)
        }
    }

    @Test
    fun `present - cancel when it is too late closes the screen as after a successful sending`() = runTest {
        val onDoneListener = lambdaRecorder<Unit> { }
        val drafts = FakeDrafts()
        // Already accepted by the SDK: the end comes whatever the screen does
        val upload = object : MediaUploadHandler {
            override suspend fun await(): Result<Unit> = withContext(NonCancellable) {
                delay(1.seconds)
                Result.success(Unit)
            }

            override fun cancel() = Unit
        }
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply { sendFileLambda = { _, _, _, _, _ -> Result.success(upload) } }
            ),
            draftService = drafts.service,
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.sendActionState is SendActionState.Sending.ReadyToUpload }.last()
            state.textEditorState.setMarkdown(A_CAPTION)
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            advanceTimeBy(100.milliseconds)
            assertThat(expectMostRecentItem().sendActionState).isInstanceOf(SendActionState.Sending.Uploading::class.java)
            state.eventSink(AttachmentsPreviewEvent.CancelAndClearSendState)
            advanceTimeBy(100.milliseconds)
            // The file could be sent again if the screen was available
            expectNoEvents()
            advanceUntilIdle()
            assertThat(expectMostRecentItem().sendActionState).isEqualTo(SendActionState.Done)
            onDoneListener.assertions().isCalledOnce()
            assertThat(drafts.texts).isEmpty()
        }
    }

    @Test
    fun `present - tapping send twice sends a single file`() = runTest {
        val uploads = mutableListOf<ControlledUpload>()
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ -> Result.success(ControlledUpload().also { uploads += it }) }
                }
            ),
            onDoneListener = { },
        )
        presenter.test {
            val state = awaitItem()
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            advanceUntilIdle()
            state.eventSink(AttachmentsPreviewEvent.CancelAndClearSendState)
            advanceUntilIdle()
            assertThat(uploads.map { it.isCancelled }).containsExactly(true)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - send image with caption success scenario`() = runTest {
        val sendImageResult =
            lambdaRecorder { _: File, _: File?, _: ImageInfo, _: String?, _: String?, _: EventId? ->
                Result.success(FakeMediaUploadHandler())
            }
        val mediaPreProcessor = FakeMediaPreProcessor().apply {
            givenImageResult()
        }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendImageLambda = sendImageResult
            },
        )
        val onDoneListener = lambdaRecorder<Unit> { }
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = mediaPreProcessor,
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            initialState.textEditorState.setMarkdown(A_CAPTION)
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.ReadyToUpload::class.java)
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.Uploading::class.java)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            sendImageResult.assertions().isCalledOnce().with(
                any(),
                any(),
                any(),
                value(A_CAPTION),
                any(),
                any(),
            )
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - send video with caption success scenario`() = runTest {
        val sendVideoResult =
            lambdaRecorder { _: File, _: File?, _: VideoInfo, _: String?, _: String?, _: EventId? ->
                Result.success(FakeMediaUploadHandler())
            }
        val mediaPreProcessor = FakeMediaPreProcessor().apply {
            givenVideoResult()
        }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendVideoLambda = sendVideoResult
            },
        )
        val onDoneListener = lambdaRecorder<Unit> { }
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = mediaPreProcessor,
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            initialState.textEditorState.setMarkdown(A_CAPTION)
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.ReadyToUpload::class.java)
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.Uploading::class.java)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            sendVideoResult.assertions().isCalledOnce().with(
                any(),
                any(),
                any(),
                value(A_CAPTION),
                any(),
                any(),
            )
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - send audio with caption success scenario`() = runTest {
        val sendAudioResult =
            lambdaRecorder<File, AudioInfo, String?, String?, EventId?, Result<FakeMediaUploadHandler>> { _, _, _, _, _ ->
                Result.success(FakeMediaUploadHandler())
            }
        val mediaPreProcessor = FakeMediaPreProcessor().apply {
            givenAudioResult()
        }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendAudioLambda = sendAudioResult
            },
        )
        val onDoneListener = lambdaRecorder<Unit> { }
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            mediaPreProcessor = mediaPreProcessor,
            onDoneListener = { onDoneListener() },
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            initialState.textEditorState.setMarkdown(A_CAPTION)
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.ReadyToUpload::class.java)
            assertThat(awaitItem().sendActionState).isInstanceOf(SendActionState.Sending.Uploading::class.java)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Done)
            sendAudioResult.assertions().isCalledOnce().with(
                any(),
                any(),
                value(A_CAPTION),
                any(),
                any(),
            )
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - send media failure scenario`() = runTest {
        val failure = MediaPreProcessor.Failure(null)
        val sendFileResult =
            lambdaRecorder<File, FileInfo, String?, String?, EventId?, Result<FakeMediaUploadHandler>> { _, _, _, _, _ ->
                Result.failure(failure)
            }
        val onDoneListenerResult = lambdaRecorder<Unit> {}
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendFileLambda = sendFileResult
            },
        )
        val presenter = createAttachmentsPreviewPresenter(room = room, onDoneListener = onDoneListenerResult)
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.ReadyToUpload(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Uploading(listOf(mediaUploadInfo)))
            val failureState = awaitItem()
            assertThat(failureState.sendActionState).isEqualTo(SendActionState.Failure(failure, listOf(mediaUploadInfo)))
            sendFileResult.assertions().isCalledOnce()
            failureState.eventSink(AttachmentsPreviewEvent.CancelAndClearSendState)
            val clearedState = awaitLastSequentialItem()
            assertThat(clearedState.sendActionState).isEqualTo(SendActionState.Sending.ReadyToUpload(listOf(mediaUploadInfo)))
        }
    }

    @Test
    fun `present - dismissing the progress dialog stops media upload`() = runTest {
        val onDoneListenerResult = lambdaRecorder<Unit> {}
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ ->
                        Result.success(FakeMediaUploadHandler())
                    }
                }
            ),
            onDoneListener = onDoneListenerResult,
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.sendActionState).isEqualTo(SendActionState.Idle)
            initialState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Processing(displayProgress = false))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.ReadyToUpload(listOf(mediaUploadInfo)))
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.Uploading(listOf(mediaUploadInfo)))
            initialState.eventSink(AttachmentsPreviewEvent.CancelAndClearSendState)
            assertThat(awaitItem().sendActionState).isEqualTo(SendActionState.Sending.ReadyToUpload(listOf(mediaUploadInfo)))
            // The sending is cancelled and the state is kept at ReadyToUpload
            ensureAllEventsConsumed()
        }
    }

    @Test
    fun `present - file too large will display error`() = runTest {
        val onDoneListenerResult = lambdaRecorder<Unit> {}

        val localMedia = aLocalMedia(uri = Uri.EMPTY, mediaInfo = anApkMediaInfo())
        val maxUploadSize = 999L // Set a max upload size smaller than the file size

        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(Attachment.Media(localMedia)),
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ ->
                        Result.success(FakeMediaUploadHandler())
                    }
                }
            ),
            onDoneListener = onDoneListenerResult,
            mediaOptimizationSelectorPresenterFactory = FakeMediaOptimizationSelectorPresenterFactory {
                MediaOptimizationSelectorState(
                    index = 0,
                    // Set a max upload size smaller than the file size
                    maxUploadSize = AsyncData.Success(maxUploadSize),
                    videoSizeEstimations = AsyncData.Uninitialized,
                    isImageOptimizationEnabled = null,
                    selectedVideoPreset = null,
                    displayMediaSelectorViews = false,
                    displayVideoPresetSelectorDialog = false,
                    eventSink = {},
                )
            }
        )

        presenter.test {
            assertThat(localMedia.info.fileSize).isGreaterThan(maxUploadSize)

            consumeItemsUntilPredicate { it.mediaOptimizationSelectorState.maxUploadSize.isSuccess() }

            assertThat(awaitItem().displayFileTooLargeError).isTrue()
        }
    }

    @Test
    fun `present - video size estimations too large will display error`() = runTest {
        val onDoneListenerResult = lambdaRecorder<Unit> {}

        val localMedia = aLocalMedia(uri = Uri.EMPTY, mediaInfo = aVideoMediaInfo())

        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(Attachment.Media(localMedia)),
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendFileLambda = { _, _, _, _, _ ->
                        Result.success(FakeMediaUploadHandler())
                    }
                }
            ),
            onDoneListener = onDoneListenerResult,
            mediaOptimizationSelectorPresenterFactory = FakeMediaOptimizationSelectorPresenterFactory {
                MediaOptimizationSelectorState(
                    index = 0,
                    // Set a max upload size smaller than the file size
                    maxUploadSize = AsyncData.Success(Long.MAX_VALUE),
                    videoSizeEstimations = AsyncData.Success(
                        persistentListOf(
                            VideoUploadEstimation(
                                preset = VideoCompressionPreset.LOW,
                                // The important field is canUpload, it will normally be based on the sizeInBytes
                                canUpload = false,
                                sizeInBytes = 0L,
                            ),
                            VideoUploadEstimation(
                                preset = VideoCompressionPreset.STANDARD,
                                canUpload = false,
                                sizeInBytes = 0L,
                            ),
                            VideoUploadEstimation(
                                preset = VideoCompressionPreset.HIGH,
                                canUpload = false,
                                sizeInBytes = 0L,
                            ),
                        )
                    ),
                    isImageOptimizationEnabled = null,
                    selectedVideoPreset = null,
                    displayMediaSelectorViews = false,
                    displayVideoPresetSelectorDialog = false,
                    eventSink = {},
                )
            }
        )

        presenter.test {
            consumeItemsUntilPredicate {
                it.mediaOptimizationSelectorState.maxUploadSize.isSuccess() &&
                    it.mediaOptimizationSelectorState.videoSizeEstimations.dataOrNull()?.isNotEmpty() == true
            }

            assertThat(awaitItem().displayFileTooLargeError).isTrue()
        }
    }

    @Test
    fun `present - applying image edits updates the attachment`() = runTest {
        val editedUri = Uri.parse("file:///tmp/edited.jpeg")
        val presenter = createAttachmentsPreviewPresenter(
            displayMediaQualitySelectorViews = true,
            attachmentImageEditor = FakeAttachmentImageEditor { _ ->
                Result.success(
                    EditedLocalMedia(
                        localMedia = aLocalMedia(uri = editedUri),
                        file = File("/tmp/edited.jpeg"),
                    )
                )
            }
        )

        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = awaitItem()
            assertThat(editorState.imageEditorState).isNotNull()

            editorState.eventSink(AttachmentsPreviewEvent.RotateImageToTheLeft)
            val rotatedState = awaitItem()
            assertThat(rotatedState.imageEditorState?.edits?.rotationQuarterTurns).isEqualTo(3)

            rotatedState.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            assertThat(awaitItem().isApplyingImageEdits).isTrue()

            val appliedState = awaitItem()
            assertThat((appliedState.attachments.first() as Attachment.Media).localMedia.uri).isEqualTo(editedUri)
            assertThat(appliedState.imageEditorState).isNull()
            assertThat(appliedState.isApplyingImageEdits).isFalse()
        }
    }

    @Test
    fun `present - reopening image editor keeps original media and previous edits`() = runTest {
        val editedUri = Uri.parse("file:///tmp/edited.jpeg")
        val originalLocalMedia = aLocalMedia(uri = mockMediaUrl)
        val cropRect = NormalizedCropRect(
            left = 0.2f,
            top = 0.15f,
            right = 0.85f,
            bottom = 0.9f,
        )
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(Attachment.Media(originalLocalMedia)),
            displayMediaQualitySelectorViews = true,
            attachmentImageEditor = FakeAttachmentImageEditor { _ ->
                Result.success(
                    EditedLocalMedia(
                        localMedia = aLocalMedia(uri = editedUri),
                        file = File("/tmp/edited.jpeg"),
                    )
                )
            }
        )

        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()

            editorState.eventSink(AttachmentsPreviewEvent.UpdateImageCropRect(cropRect))
            val croppedState = awaitItem()
            croppedState.eventSink(AttachmentsPreviewEvent.RotateImageToTheLeft)
            val rotatedState = awaitItem()
            rotatedState.eventSink(AttachmentsPreviewEvent.FlipImageHorizontally)
            val flippedHorizontallyState = awaitItem()
            flippedHorizontallyState.eventSink(AttachmentsPreviewEvent.FlipImageVertically)
            val flippedState = awaitItem()
            flippedState.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)

            val appliedState = consumeItemsUntilPredicate { !it.isApplyingImageEdits && it.imageEditorState == null }.last()
            assertThat((appliedState.attachments.first() as Attachment.Media).localMedia.uri).isEqualTo(editedUri)

            appliedState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val reopenedState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()
            assertThat(reopenedState.imageEditorState!!.localMedia.uri).isEqualTo(originalLocalMedia.uri)
            val rotatedCropRect = NormalizedCropRect(
                left = cropRect.top,
                top = 1f - cropRect.right,
                right = cropRect.bottom,
                bottom = 1f - cropRect.left,
            )
            val flippedCropRect = NormalizedCropRect(
                left = 1f - rotatedCropRect.right,
                top = 1f - rotatedCropRect.bottom,
                right = 1f - rotatedCropRect.left,
                bottom = 1f - rotatedCropRect.top,
            )
            reopenedState.imageEditorState.edits.cropRect.assertIsSimilarTo(flippedCropRect)
            assertThat(reopenedState.imageEditorState.edits.rotationQuarterTurns).isEqualTo(3)
            assertThat(reopenedState.imageEditorState.edits.rotationDegrees).isEqualTo(270)
            assertThat(reopenedState.imageEditorState.edits.isFlippedHorizontally).isTrue()
            assertThat(reopenedState.imageEditorState.edits.isFlippedVertically).isTrue()
        }
    }

    @Test
    fun `present - image editor flip events update edits`() = runTest {
        val presenter = createAttachmentsPreviewPresenter(displayMediaQualitySelectorViews = true)

        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()

            editorState.eventSink(AttachmentsPreviewEvent.FlipImageHorizontally)
            val flippedHorizontallyState = awaitItem()
            assertThat(flippedHorizontallyState.imageEditorState?.edits?.isFlippedHorizontally).isTrue()

            flippedHorizontallyState.eventSink(AttachmentsPreviewEvent.FlipImageVertically)
            val flippedState = awaitItem()
            assertThat(flippedState.imageEditorState?.edits?.isFlippedVertically).isTrue()
        }
    }

    @Test
    fun `present - sendAsFile attachment is pre-processed without image compression`() = runTest {
        // Even though the user has enabled "Optimize media quality" globally, picking the file
        // through the Files picker (sendAsFile = true) must skip compression. Regression test
        // for https://github.com/element-hq/element-x-android/issues/6365
        val mediaPreProcessor = FakeMediaPreProcessor()
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(
                Attachment.Media(
                    localMedia = aLocalMedia(mockMediaUrl, anImageMediaInfo()),
                    sendAsFile = true,
                )
            ),
            mediaPreProcessor = mediaPreProcessor,
            // Selector views are hidden in the sendAsFile flow, which triggers the auto pre-process path.
            displayMediaQualitySelectorViews = false,
            mediaOptimizationConfigProvider = FakeMediaOptimizationConfigProvider(
                config = MediaOptimizationConfig(
                    compressImages = false,
                    videoCompressionPreset = VideoCompressionPreset.HIGH,
                )
            ),
        )

        presenter.test {
            consumeItemsUntilPredicate { mediaPreProcessor.processCallCount > 0 }
            assertThat(mediaPreProcessor.lastMediaOptimizationConfig).isEqualTo(
                MediaOptimizationConfig(
                    compressImages = false,
                    videoCompressionPreset = VideoCompressionPreset.HIGH,
                )
            )
        }
    }

    @Test
    fun `present - sending edited media keeps the edited file available until upload starts`() = runTest {
        val editedFile = createTempFile(suffix = ".jpeg").toFile().apply {
            writeText("edited-media")
        }
        val sendFileResult =
            lambdaRecorder<File, FileInfo, String?, String?, EventId?, Result<FakeMediaUploadHandler>> { file, _, _, _, _ ->
                assertThat(file.exists()).isTrue()
                Result.success(FakeMediaUploadHandler())
            }
        val room = FakeJoinedRoom(
            liveTimeline = FakeTimeline().apply {
                sendFileLambda = sendFileResult
            },
        )
        val presenter = createAttachmentsPreviewPresenter(
            room = room,
            displayMediaQualitySelectorViews = true,
            onDoneListener = OnDoneListener {},
            mediaPreProcessor = FakeMediaPreProcessor().apply {
                givenResult(
                    Result.success(
                        MediaUploadInfo.AnyFile(
                            file = editedFile,
                            fileInfo = FileInfo(
                                mimetype = MimeTypes.Jpeg,
                                size = editedFile.length(),
                                thumbnailInfo = null,
                                thumbnailSource = null,
                            )
                        )
                    )
                )
            },
            attachmentImageEditor = FakeAttachmentImageEditor { _ ->
                Result.success(
                    EditedLocalMedia(
                        localMedia = aLocalMedia(uri = editedFile.toUri()),
                        file = editedFile,
                    )
                )
            }
        )

        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()

            editorState.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            val appliedState = consumeItemsUntilPredicate { !it.isApplyingImageEdits && it.imageEditorState == null }.last()

            appliedState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            consumeItemsUntilPredicate { it.sendActionState == SendActionState.Done }

            sendFileResult.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - image with generic mime type and png extension is still editable`() = runTest {
        val localMedia = aLocalMedia(
            uri = mockMediaUrl,
            mediaInfo = anImageMediaInfo().copy(
                mimeType = MimeTypes.OctetStream,
                filename = "Screenshot.png",
                fileExtension = "png",
            ),
        )
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(Attachment.Media(localMedia)),
        )
        presenter.test {
            skipItems(1)
            val initialState = awaitItem()
            assertThat(initialState.canEditImage).isTrue()

            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()
            assertThat(editorState.imageEditorState).isNotNull()
        }
    }

    @Test
    fun `present - image can still be edited when editor can decode it despite generic media info`() = runTest {
        val localMedia = aLocalMedia(
            uri = mockMediaUrl,
            mediaInfo = anImageMediaInfo().copy(
                mimeType = MimeTypes.OctetStream,
                filename = "",
                fileExtension = "",
            ),
        )
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(Attachment.Media(localMedia)),
            attachmentImageEditor = FakeAttachmentImageEditor(
                canEditResult = true,
            ) {
                Result.success(
                    EditedLocalMedia(
                        localMedia = localMedia.copy(uri = Uri.parse("file:///tmp/decoded.jpeg")),
                        file = File("/tmp/decoded.jpeg"),
                    )
                )
            }
        )

        presenter.test {
            val initialState = consumeItemsUntilPredicate { it.canEditImage }.last()
            assertThat(initialState.canEditImage).isTrue()

            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()
            assertThat(editorState.imageEditorState).isNotNull()
        }
    }

    @Test
    fun `present - sendAsFile video is pre-processed with best fitting preset`() = runTest {
        val mediaPreProcessor = FakeMediaPreProcessor()
        val presenter = createAttachmentsPreviewPresenter(
            attachments = listOf(
                Attachment.Media(
                    localMedia = aLocalMedia(mockMediaUrl, aVideoMediaInfo()),
                    sendAsFile = true,
                )
            ),
            mediaPreProcessor = mediaPreProcessor,
            // Selector views are hidden in the sendAsFile flow, which triggers the auto pre-process path.
            displayMediaQualitySelectorViews = false,
            mediaOptimizationSelectorPresenterFactory = FakeMediaOptimizationSelectorPresenterFactory {
                MediaOptimizationSelectorState(
                    index = 0,
                    maxUploadSize = AsyncData.Success(250_000_000L),
                    videoSizeEstimations = AsyncData.Success(
                        persistentListOf(
                            VideoUploadEstimation(VideoCompressionPreset.HIGH, sizeInBytes = 513_216_000L, canUpload = false),
                            VideoUploadEstimation(VideoCompressionPreset.STANDARD, sizeInBytes = 228_096_000L, canUpload = true),
                            VideoUploadEstimation(VideoCompressionPreset.LOW, sizeInBytes = 57_024_000L, canUpload = true),
                        )
                    ),
                    isImageOptimizationEnabled = false,
                    selectedVideoPreset = VideoCompressionPreset.STANDARD,
                    displayMediaSelectorViews = false,
                    displayVideoPresetSelectorDialog = false,
                    eventSink = {},
                )
            },
            mediaOptimizationConfigProvider = FakeMediaOptimizationConfigProvider(
                config = MediaOptimizationConfig(
                    compressImages = true,
                    videoCompressionPreset = VideoCompressionPreset.LOW,
                )
            ),
        )

        presenter.test {
            consumeItemsUntilPredicate { mediaPreProcessor.processCallCount > 0 }
            assertThat(mediaPreProcessor.lastMediaOptimizationConfig).isEqualTo(
                MediaOptimizationConfig(
                    compressImages = false,
                    videoCompressionPreset = VideoCompressionPreset.STANDARD,
                )
            )
        }
    }

    @Test
    fun `present - sending gallery after image edits restarts preprocessing`() = runTest {
        val sendGalleryResult =
            lambdaRecorder<List<GalleryItemInfo>, String?, String?, EventId?, Result<FakeMediaUploadHandler>> { _, _, _, _ ->
                Result.success(FakeMediaUploadHandler())
            }
        val firstLocalMedia = aLocalMedia(uri = Uri.parse("file:///tmp/original-1.jpeg"))
        val secondLocalMedia = aLocalMedia(uri = Uri.parse("file:///tmp/original-2.jpeg"))
        val editedUri = Uri.parse("file:///tmp/edited-1.jpeg")
        val onDoneListener = lambdaRecorder<Unit> { }
        val presenter = createAttachmentsPreviewPresenter(
            room = FakeJoinedRoom(
                liveTimeline = FakeTimeline().apply {
                    sendGalleryLambda = sendGalleryResult
                },
            ),
            attachments = persistentListOf(
                aMediaAttachment(firstLocalMedia),
                aMediaAttachment(secondLocalMedia),
            ),
            displayMediaQualitySelectorViews = false,
            attachmentImageEditor = FakeAttachmentImageEditor { _ ->
                Result.success(
                    EditedLocalMedia(
                        localMedia = firstLocalMedia.copy(uri = editedUri),
                        file = File("/tmp/edited-1.jpeg"),
                    )
                )
            },
            onDoneListener = OnDoneListener { onDoneListener() },
        )

        presenter.test {
            val initialState = awaitItem()
            initialState.eventSink(AttachmentsPreviewEvent.OpenImageEditor)
            val editorState = consumeItemsUntilPredicate { it.imageEditorState != null }.last()

            editorState.eventSink(AttachmentsPreviewEvent.ApplyImageEdits)
            val appliedState = consumeItemsUntilPredicate { !it.isApplyingImageEdits && it.imageEditorState == null }.last()

            appliedState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            consumeItemsUntilPredicate { it.sendActionState == SendActionState.Done }

            sendGalleryResult.assertions().isCalledOnce()
            onDoneListener.assertions().isCalledOnce()
        }
    }

    @Test
    fun `present - photos can only be added to one taken with the camera`() = runTest {
        createAttachmentsPreviewPresenter().test {
            assertThat(awaitItem().cameraSession).isNull()
            cancelAndIgnoreRemainingEvents()
        }
        createCameraPreviewPresenter().test {
            val cameraSession = awaitItem().cameraSession!!
            assertThat(cameraSession.maxPhotos).isEqualTo(10)
            assertThat(cameraSession.canUndoRemoval).isFalse()
            assertThat(cameraSession.displayDiscardConfirmation).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a photo taken from the screen is added and displayed`() = runTest {
        val picker = FakePickerProvider()
        createCameraPreviewPresenter(pickerProvider = picker).test {
            val state = takePhotos(picker, count = 1)
            assertThat(state.uris()).containsExactly(firstPhotoUri, aPhotoUri(1)).inOrder()
            assertThat(state.currentIndex).isEqualTo(1)
            // Both are ready to be sent
            val readyState = consumeItemsUntilPredicate { it.preparedCount() == 2 }.last()
            assertThat(readyState.attachments).hasSize(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - closing the camera without a photo changes nothing`() = runTest {
        val picker = FakePickerProvider()
        createCameraPreviewPresenter(pickerProvider = picker).test {
            val state = consumeItemsUntilPredicate { it.preparedCount() == 1 }.last()
            picker.givenResult(null)
            state.eventSink(AttachmentsPreviewEvent.AddPhoto)
            advanceUntilIdle()
            expectNoEvents()
        }
    }

    @Test
    fun `present - the camera waits for the permission`() = runTest {
        val picker = FakePickerProvider().apply { givenResult(aPhotoUri(1)) }
        val permissionsPresenter = FakePermissionsPresenter()
        createCameraPreviewPresenter(pickerProvider = picker, permissionsPresenter = permissionsPresenter).test {
            val state = consumeItemsUntilPredicate { it.preparedCount() == 1 }.last()
            state.eventSink(AttachmentsPreviewEvent.AddPhoto)
            advanceUntilIdle()
            assertThat(state.attachments).hasSize(1)
            permissionsPresenter.setPermissionGranted()
            consumeItemsUntilPredicate { it.attachments.size == 2 }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - no more than ten photos`() = runTest {
        val picker = FakePickerProvider()
        createCameraPreviewPresenter(pickerProvider = picker).test {
            val state = takePhotos(picker, count = 9)
            assertThat(state.attachments).hasSize(10)
            picker.givenResult(aPhotoUri(10))
            state.eventSink(AttachmentsPreviewEvent.AddPhoto)
            advanceUntilIdle()
            assertThat(expectMostRecentItem().attachments).hasSize(10)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a removed photo can be restored at its place`() = runTest {
        val picker = FakePickerProvider()
        val deletedUris = mutableListOf<Uri?>()
        createCameraPreviewPresenter(
            pickerProvider = picker,
            temporaryUriDeleter = FakeTemporaryUriDeleter { deletedUris += it },
        ).test {
            takePhotos(picker, count = 2).eventSink(AttachmentsPreviewEvent.RemoveAttachment(1))
            val removedState = consumeItemsUntilPredicate { it.cameraSession?.canUndoRemoval == true }.last()
            assertThat(removedState.uris()).containsExactly(firstPhotoUri, aPhotoUri(2)).inOrder()
            assertThat(removedState.currentIndex).isEqualTo(1)
            removedState.eventSink(AttachmentsPreviewEvent.UndoRemoval)
            val restoredState = consumeItemsUntilPredicate { it.attachments.size == 3 && it.currentIndex == 1 }.last()
            assertThat(restoredState.uris()).containsExactly(firstPhotoUri, aPhotoUri(1), aPhotoUri(2)).inOrder()
            assertThat(restoredState.cameraSession?.canUndoRemoval).isFalse()
            advanceUntilIdle()
            assertThat(deletedUris).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a removed photo is deleted once it can no longer be restored`() = runTest {
        val picker = FakePickerProvider()
        val deletedUris = mutableListOf<Uri?>()
        createCameraPreviewPresenter(
            pickerProvider = picker,
            temporaryUriDeleter = FakeTemporaryUriDeleter { deletedUris += it },
        ).test {
            takePhotos(picker, count = 1).eventSink(AttachmentsPreviewEvent.RemoveAttachment(1))
            val removedState = consumeItemsUntilPredicate { it.cameraSession?.canUndoRemoval == true }.last()
            assertThat(removedState.currentIndex).isEqualTo(0)
            assertThat(deletedUris).isEmpty()
            advanceTimeBy(7.seconds)
            val lastState = consumeItemsUntilPredicate { it.cameraSession?.canUndoRemoval == false }.last()
            assertThat(deletedUris).containsExactly(aPhotoUri(1))
            // The last one is not removed
            lastState.eventSink(AttachmentsPreviewEvent.RemoveAttachment(0))
            advanceUntilIdle()
            assertThat(deletedUris).hasSize(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - leaving several photos asks for a confirmation`() = runTest {
        val picker = FakePickerProvider()
        val deletedUris = mutableListOf<Uri?>()
        val onDoneListener = lambdaRecorder<Unit> { }
        createCameraPreviewPresenter(
            pickerProvider = picker,
            temporaryUriDeleter = FakeTemporaryUriDeleter { deletedUris += it },
            onDoneListener = { onDoneListener() },
        ).test {
            takePhotos(picker, count = 1).eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            val askingState = consumeItemsUntilPredicate { it.cameraSession?.displayDiscardConfirmation == true }.last()
            askingState.eventSink(AttachmentsPreviewEvent.KeepMedia)
            val keptState = consumeItemsUntilPredicate { it.cameraSession?.displayDiscardConfirmation == false }.last()
            assertThat(keptState.attachments).hasSize(2)
            onDoneListener.assertions().isNeverCalled()
            keptState.eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            consumeItemsUntilPredicate { it.cameraSession?.displayDiscardConfirmation == true }
            keptState.eventSink(AttachmentsPreviewEvent.ConfirmDiscard)
            advanceUntilIdle()
            onDoneListener.assertions().isCalledOnce()
            assertThat(deletedUris).containsExactly(firstPhotoUri, aPhotoUri(1))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - leaving a single photo does not ask for a confirmation`() = runTest {
        val onDoneListener = lambdaRecorder<Unit> { }
        createCameraPreviewPresenter(onDoneListener = { onDoneListener() }).test {
            awaitItem().eventSink(AttachmentsPreviewEvent.CancelAndDismiss)
            advanceUntilIdle()
            onDoneListener.assertions().isCalledOnce()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - photos are sent one by one, the first one with the caption and the reply`() = runTest {
        val picker = FakePickerProvider()
        val sent = mutableListOf<Pair<String?, EventId?>>()
        val deletedUris = mutableListOf<Uri?>()
        val onDoneListener = lambdaRecorder<Unit> { }
        createCameraPreviewPresenter(
            pickerProvider = picker,
            inReplyToEventId = AN_EVENT_ID,
            temporaryUriDeleter = FakeTemporaryUriDeleter { deletedUris += it },
            onDoneListener = { onDoneListener() },
            // No gallery: its lambda is not set
            timeline = FakeTimeline().apply {
                sendFileLambda = { _, _, caption, _, inReplyTo ->
                    sent += caption to inReplyTo
                    Result.success(FakeMediaUploadHandler())
                }
            },
        ).test {
            val state = takePhotos(picker, count = 2)
            state.textEditorState.setMarkdown(A_CAPTION)
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            consumeItemsUntilPredicate { it.sendActionState == SendActionState.Done }
            advanceUntilIdle()
            assertThat(sent).containsExactly(A_CAPTION to AN_EVENT_ID, null to null, null to null).inOrder()
            assertThat(deletedUris).containsExactly(firstPhotoUri, aPhotoUri(1), aPhotoUri(2))
            onDoneListener.assertions().isCalledOnce()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - trying again after a failure does not send the first photos twice`() = runTest {
        val picker = FakePickerProvider()
        val attempts = mutableListOf<Pair<String?, EventId?>>()
        createCameraPreviewPresenter(
            pickerProvider = picker,
            inReplyToEventId = AN_EVENT_ID,
            onDoneListener = { },
            timeline = FakeTimeline().apply {
                sendFileLambda = { _, _, caption, _, inReplyTo ->
                    attempts += caption to inReplyTo
                    // The second one fails, once
                    if (attempts.size == 2) Result.failure(AN_EXCEPTION) else Result.success(FakeMediaUploadHandler())
                }
            },
        ).test {
            val state = takePhotos(picker, count = 2)
            state.textEditorState.setMarkdown(A_CAPTION)
            state.eventSink(AttachmentsPreviewEvent.SendAttachment)
            val failureState = consumeItemsUntilPredicate { it.sendActionState is SendActionState.Failure }.last()
            assertThat(failureState.uris()).containsExactly(aPhotoUri(1), aPhotoUri(2)).inOrder()
            assertThat(failureState.preparedCount()).isEqualTo(2)
            failureState.eventSink(AttachmentsPreviewEvent.SendAttachment)
            consumeItemsUntilPredicate { it.sendActionState == SendActionState.Done }
            // Sent, failed, then the two which were left
            assertThat(attempts).containsExactly(A_CAPTION to AN_EVENT_ID, null to null, null to null, null to null).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private val firstPhotoUri = "content://camera/0".toUri()

    private fun aPhotoUri(index: Int) = "content://camera/$index".toUri()

    private fun AttachmentsPreviewState.uris() = attachments.map { (it as Attachment.Media).localMedia.uri }

    private fun AttachmentsPreviewState.preparedCount() = sendActionState.mediaUploadInfoList()?.size

    /** Adds [count] photos to the first one, then waits for the screen to display the last of them. */
    private suspend fun TurbineTestContext<AttachmentsPreviewState>.takePhotos(
        picker: FakePickerProvider,
        count: Int,
    ): AttachmentsPreviewState {
        var state = awaitItem()
        for (index in 1..count) {
            picker.givenResult(aPhotoUri(index))
            state.eventSink(AttachmentsPreviewEvent.AddPhoto)
            state = consumeItemsUntilPredicate { it.attachments.size == index + 1 && it.currentIndex == index }.last()
        }
        return state
    }

    private fun TestScope.createCameraPreviewPresenter(
        pickerProvider: FakePickerProvider = FakePickerProvider(),
        permissionsPresenter: PermissionsPresenter = FakePermissionsPresenter(aPermissionsState(showDialog = false, permissionGranted = true)),
        temporaryUriDeleter: TemporaryUriDeleter = FakeTemporaryUriDeleter {},
        timeline: FakeTimeline = FakeTimeline(),
        inReplyToEventId: EventId? = null,
        onDoneListener: OnDoneListener = OnDoneListener { lambdaError() },
    ) = createAttachmentsPreviewPresenter(
        attachments = listOf(aMediaAttachment(aLocalMedia(uri = firstPhotoUri), isFromCamera = true)),
        room = FakeJoinedRoom(liveTimeline = timeline),
        pickerProvider = pickerProvider,
        permissionsPresenter = permissionsPresenter,
        temporaryUriDeleter = temporaryUriDeleter,
        inReplyToEventId = inReplyToEventId,
        onDoneListener = onDoneListener,
    )

    /** A pre-processor that writes a real file into the directory it is given. */
    private fun aFilePreProcessor(onFileCreated: (File) -> Unit) = FakeMediaPreProcessor(
        processLambda = { into ->
            val file = into.newFileNamed("photo.jpg").apply { writeText("bytes") }
            onFileCreated(file)
            Result.success(
                MediaUploadInfo.AnyFile(
                    file = file,
                    fileInfo = FileInfo(
                        mimetype = MimeTypes.Jpeg,
                        size = file.length(),
                        thumbnailInfo = null,
                        thumbnailSource = null,
                    ),
                )
            )
        },
    )

    private fun TestScope.createAttachmentsPreviewPresenter(
        attachments: List<Attachment> = listOf(
            aMediaAttachment(
                aLocalMedia(
                    uri = mockMediaUrl,
                )
            ),
        ),
        room: JoinedRoom = FakeJoinedRoom(),
        timelineMode: Timeline.Mode = Timeline.Mode.Live,
        mentionLinkBuilder: MentionLinkBuilder = FakeMentionLinkBuilder(),
        mediaPreProcessor: MediaPreProcessor = FakeMediaPreProcessor(),
        onDoneListener: OnDoneListener = OnDoneListener { lambdaError() },
        displayMediaQualitySelectorViews: Boolean = false,
        mediaOptimizationSelectorPresenterFactory: FakeMediaOptimizationSelectorPresenterFactory = FakeMediaOptimizationSelectorPresenterFactory(
            fakePresenter = {
                MediaOptimizationSelectorState(
                    index = 0,
                    maxUploadSize = AsyncData.Uninitialized,
                    videoSizeEstimations = AsyncData.Uninitialized,
                    isImageOptimizationEnabled = null,
                    selectedVideoPreset = null,
                    displayMediaSelectorViews = displayMediaQualitySelectorViews,
                    displayVideoPresetSelectorDialog = false,
                    eventSink = {},
                )
            }
        ),
        mediaOptimizationConfigProvider: FakeMediaOptimizationConfigProvider = FakeMediaOptimizationConfigProvider(),
        attachmentImageEditor: AttachmentImageEditor = FakeAttachmentImageEditor { _ ->
            val localMediaResult = (attachments.first() as? Attachment.Media)?.localMedia?.copy(uri = Uri.parse("file:///tmp/default-edited.jpeg"))
            if (localMediaResult != null) {
                Result.success(
                    EditedLocalMedia(
                        localMedia = localMediaResult,
                        file = File("/tmp/default-edited.jpeg"),
                    )
                )
            } else {
                Result.failure(IllegalStateException("Check test values"))
            }
        },
        videoCompressionPresetSelector: VideoCompressionPresetSelector = VideoCompressionPresetSelector(),
        outgoingFiles: OutgoingFiles = OutgoingFiles(temporaryFolder.root),
        temporaryUriDeleter: TemporaryUriDeleter = FakeTemporaryUriDeleter {},
        draftService: ComposerDraftService = FakeComposerDraftService(),
        inReplyToEventId: EventId? = null,
        pickerProvider: PickerProvider = FakePickerProvider(),
        permissionsPresenter: PermissionsPresenter = FakePermissionsPresenter(),
    ): AttachmentsPreviewPresenter {
        return AttachmentsPreviewPresenter(
            attachments = attachments.toImmutableList(),
            onDoneListener = onDoneListener,
            mediaSenderFactory = MediaSenderFactory { mode ->
                DefaultMediaSender(
                    preProcessor = mediaPreProcessor,
                    room = room,
                    timelineMode = mode,
                    outgoingFiles = OutgoingFiles(temporaryFolder.root),
                    mediaOptimizationConfigProvider = {
                        MediaOptimizationConfig(compressImages = true, videoCompressionPreset = VideoCompressionPreset.STANDARD)
                    }
                )
            },
            mentionLinkBuilder = mentionLinkBuilder,
            outgoingFiles = outgoingFiles,
            temporaryUriDeleter = temporaryUriDeleter,
            attachmentImageEditor = attachmentImageEditor,
            sessionCoroutineScope = this,
            dispatchers = testCoroutineDispatchers(),
            mediaOptimizationSelectorPresenterFactory = mediaOptimizationSelectorPresenterFactory,
            videoCompressionPresetSelector = videoCompressionPresetSelector,
            timelineMode = timelineMode,
            inReplyToEventId = inReplyToEventId,
            mediaOptimizationConfigProvider = mediaOptimizationConfigProvider,
            unsentCaption = UnsentCaption(
                room = room,
                draftService = draftService,
                messageComposerContext = FakeMessageComposerContext(),
            ),
            pickerProvider = pickerProvider,
            localMediaFactory = FakeLocalMediaFactory(mockMediaUrl),
            permissionsPresenterFactory = FakePermissionsPresenterFactory(permissionsPresenter),
        )
    }

    /** The texts of the stored drafts, by thread; `null` is the room itself. */
    private class FakeDrafts(vararg drafts: Pair<ThreadId?, String>) {
        val texts = mutableMapOf(*drafts)
        val service = FakeComposerDraftService().apply {
            loadDraftLambda = { _, threadRoot, _ ->
                texts[threadRoot]?.let { ComposerDraft(plainText = it, htmlText = null, draftType = ComposerDraftType.NewMessage) }
            }
            saveDraftLambda = { _, threadRoot, draft, _ -> texts[threadRoot] = draft?.plainText.orEmpty() }
        }
    }

    /** Like the SDK, goes on until it is cancelled itself: leaving [await] is not enough. */
    private class ControlledUpload : MediaUploadHandler {
        val finish = CompletableDeferred<Unit>()
        var isCancelled = false
            private set
        val isSent get() = finish.isCompleted && !isCancelled

        override suspend fun await(): Result<Unit> {
            finish.await()
            return Result.success(Unit)
        }

        override fun cancel() {
            isCancelled = true
        }
    }

    private class FakeAttachmentImageEditor(
        private val canEditResult: Boolean = true,
        private val result: (into: TempDirectory) -> Result<EditedLocalMedia>,
    ) : AttachmentImageEditor {
        override suspend fun canEdit(localMedia: LocalMedia): Boolean {
            return canEditResult
        }

        override suspend fun exportEdits(
            localMedia: LocalMedia,
            edits: AttachmentImageEdits,
            into: TempDirectory,
        ): Result<EditedLocalMedia> {
            return result(into)
        }
    }

    private val mediaUploadInfo = MediaUploadInfo.AnyFile(
        File("test"),
        FileInfo(
            mimetype = MimeTypes.Any,
            size = 999L,
            thumbnailInfo = null,
            thumbnailSource = null,
        )
    )
}

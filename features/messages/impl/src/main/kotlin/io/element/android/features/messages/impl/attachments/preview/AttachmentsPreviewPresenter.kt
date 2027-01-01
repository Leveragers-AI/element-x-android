/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview

import android.Manifest
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.appconfig.LeveragersConfig
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEditor
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEditorState
import io.element.android.features.messages.impl.attachments.preview.imageeditor.AttachmentImageEdits
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorPresenter
import io.element.android.features.messages.impl.attachments.video.MediaOptimizationSelectorState
import io.element.android.features.messages.impl.attachments.video.VideoCompressionPresetSelector
import io.element.android.features.messages.impl.leveragers.UnsentCaption
import io.element.android.libraries.androidutils.file.OutgoingFiles
import io.element.android.libraries.androidutils.file.TempDirectory
import io.element.android.libraries.androidutils.file.TemporaryUriDeleter
import io.element.android.libraries.androidutils.file.safeDelete
import io.element.android.libraries.androidutils.hash.hash
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.coroutine.firstInstanceOf
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.permalink.MentionLinkBuilder
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.mediapickers.api.PickerProvider
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfig
import io.element.android.libraries.mediaupload.api.MediaOptimizationConfigProvider
import io.element.android.libraries.mediaupload.api.MediaSenderFactory
import io.element.android.libraries.mediaupload.api.MediaUploadInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMediaFactory
import io.element.android.libraries.permissions.api.PermissionsEvent
import io.element.android.libraries.permissions.api.PermissionsPresenter
import io.element.android.libraries.preferences.api.store.VideoCompressionPreset
import io.element.android.libraries.textcomposer.model.TextEditorState
import io.element.android.libraries.textcomposer.model.rememberMarkdownTextEditorState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.time.Duration.Companion.seconds

@AssistedInject
class AttachmentsPreviewPresenter(
    @Assisted private val attachments: ImmutableList<Attachment>,
    @Assisted private val onDoneListener: OnDoneListener,
    @Assisted private val timelineMode: Timeline.Mode,
    @Assisted private val inReplyToEventId: EventId?,
    mediaSenderFactory: MediaSenderFactory,
    private val mentionLinkBuilder: MentionLinkBuilder,
    private val outgoingFiles: OutgoingFiles,
    private val temporaryUriDeleter: TemporaryUriDeleter,
    private val attachmentImageEditor: AttachmentImageEditor,
    private val mediaOptimizationSelectorPresenterFactory: MediaOptimizationSelectorPresenter.Factory,
    private val videoCompressionPresetSelector: VideoCompressionPresetSelector,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    private val dispatchers: CoroutineDispatchers,
    private val mediaOptimizationConfigProvider: MediaOptimizationConfigProvider,
    private val unsentCaption: UnsentCaption,
    private val pickerProvider: PickerProvider,
    private val localMediaFactory: LocalMediaFactory,
    permissionsPresenterFactory: PermissionsPresenter.Factory,
) : Presenter<AttachmentsPreviewState> {
    @AssistedFactory
    interface Factory {
        fun create(
            attachments: ImmutableList<Attachment>,
            timelineMode: Timeline.Mode,
            onDoneListener: OnDoneListener,
            inReplyToEventId: EventId?,
        ): AttachmentsPreviewPresenter
    }

    /**
     * @property attachment what will be sent: the [source], or its edited version.
     * @property edits the edits made to the [source].
     * @property source what was given to this screen, or added from it.
     * @property editedFile the temporary file of the edited version, if any.
     */
    data class AttachmentAndEdits(
        val attachment: Attachment,
        val edits: AttachmentImageEdits = AttachmentImageEdits(),
        val source: Attachment = attachment,
        val editedFile: File? = null,
    )

    private data class RemovedAttachment(
        val item: AttachmentAndEdits,
        val index: Int,
    )

    private val mediaSender = mediaSenderFactory.create(timelineMode)
    private val cameraPermissionPresenter = permissionsPresenterFactory.create(Manifest.permission.CAMERA)

    /**
     * Leveragers: this screen was opened by taking a photo, others can be taken from it. They are sent one by one, as our server
     * does not read galleries.
     */
    private val isCameraSession = LeveragersConfig.MAX_PHOTOS_IN_A_ROW > 1 &&
        (attachments.singleOrNull() as? Attachment.Media)?.isFromCamera == true

    @Composable
    override fun present(): AttachmentsPreviewState {
        val coroutineScope = rememberCoroutineScope()

        val sendActionState = remember {
            mutableStateOf<SendActionState>(SendActionState.Idle)
        }
        var canEditImage by remember { mutableStateOf(false) }
        var imageEditorState by remember { mutableStateOf<AttachmentImageEditorState?>(null) }
        var isApplyingImageEdits by remember { mutableStateOf(false) }
        var displayImageEditError by remember { mutableStateOf(false) }

        val markdownTextEditorState = rememberMarkdownTextEditorState(initialText = null, initialFocus = false)
        val textEditorState by rememberUpdatedState(
            TextEditorState.Markdown(markdownTextEditorState, isRoomEncrypted = null)
        )

        // Waits for the media to be ready, then starts uploadJob, which outlives this screen.
        val ongoingSendAttachmentJob = remember { mutableStateOf<Job?>(null) }
        var uploadJob by remember { mutableStateOf<Job?>(null) }
        var isDismissing by remember { mutableStateOf(false) }

        var currentIndex by remember { mutableIntStateOf(0) }

        // The photos taken from this screen exist nowhere else, they must survive the app being killed while the camera is open.
        var attachmentsAndEdits by rememberSaveable(stateSaver = attachmentsSaver) {
            mutableStateOf(attachments.map { AttachmentAndEdits(it) })
        }
        var removedAttachment by remember { mutableStateOf<RemovedAttachment?>(null) }
        var isAddingPhoto by remember { mutableStateOf(false) }
        var displayDiscardConfirmation by remember { mutableStateOf(false) }
        // Once the first one has left, with the caption and the reply, the others go without them.
        var isPartlySent by remember { mutableStateOf(false) }

        val editedAttachments by remember {
            derivedStateOf {
                attachmentsAndEdits.map { it.attachment }.toImmutableList()
            }
        }

        var preprocessMediaJob by remember { mutableStateOf<Job?>(null) }
        // Every temporary file this screen produces, for as long as it is open.
        val uploadDirectory = remember { outgoingFiles.newDirectory() }
        DisposableEffect(Unit) {
            onDispose {
                // Unless an upload is still reading them.
                if (sendActionState.value !is SendActionState.Sending.Uploading) {
                    uploadDirectory.delete()
                }
            }
        }

        val mediaOptimizationSelectorStates by rememberUpdatedState(
            attachmentsAndEdits
                .map { it.source }
                .filterIsInstance<Attachment.Media>()
                .mapIndexed { index, attachment ->
                    key(attachment) {
                        remember {
                            mediaOptimizationSelectorPresenterFactory.create(
                                index = index,
                                localMedia = attachment.localMedia,
                                sendAsFile = attachment.sendAsFile,
                            )
                        }.present()
                    }
                }
                .toImmutableList()
        )

        val observableSendState = snapshotFlow { sendActionState.value }

        var displayFileTooLargeError by remember { mutableStateOf(false) }

        LaunchedEffect(
            mediaOptimizationSelectorStates,
            imageEditorState,
            isApplyingImageEdits,
            editedAttachments,
        ) {
            if (mediaOptimizationSelectorStates.any { it.displayMediaSelectorViews == true } ||
                imageEditorState != null ||
                isApplyingImageEdits
            ) {
                // If any of the media optimization selectors are displayed, we don't want to pre-process the media yet
                return@LaunchedEffect
            }
            // Once a send has been requested, re-preparing would move the state off Uploading and
            // pull the files out from under it on the way out.
            if (ongoingSendAttachmentJob.value?.isActive == true || sendActionState.value.isSendStarted()) {
                return@LaunchedEffect
            }
            // If the media optimization selector is not displayed, we can pre-process the media
            // to prepare it for sending. This is done to avoid blocking the UI thread when the
            // user clicks on the send button.
            val attachmentsToPrepare = editedAttachments
            val configs = attachmentsToPrepare.zip(mediaOptimizationSelectorStates) { attachment, mediaOptimizationSelectorState ->
                getAutoPreprocessMediaOptimizationConfig(
                    mediaAttachment = attachment as Attachment.Media,
                    mediaOptimizationSelectorState = mediaOptimizationSelectorState,
                )
            }
            preprocessMediaJob?.cancel()
            resetPreparedMedia(sendActionState)
            preprocessMediaJob = coroutineScope.launch(dispatchers.io) {
                preProcessAttachments(
                    attachments = attachmentsToPrepare,
                    mediaOptimizationConfigs = configs,
                    displayProgress = false,
                    into = uploadDirectory,
                    sendActionState = sendActionState,
                )
            }
        }

        val currentSource = attachmentsAndEdits.getOrNull(currentIndex)?.source
        LaunchedEffect(currentIndex, currentSource) {
            val currentMedia = (currentSource as? Attachment.Media)?.localMedia
            if (currentMedia != null) {
                canEditImage = currentMedia.info.canEditImage() || attachmentImageEditor.canEdit(currentMedia)
            }
        }

        val maxUploadSize = mediaOptimizationSelectorStates.firstNotNullOfOrNull {
            it.maxUploadSize.dataOrNull()
        }
        LaunchedEffect(maxUploadSize) {
            if (maxUploadSize != null) {
                // If file size is not known, we're permissive and allow sending. The SDK will cancel the upload if needed.
                displayFileTooLargeError = attachmentsAndEdits.map { it.source }.any { attachment ->
                    when (attachment) {
                        is Attachment.Media -> {
                            val isImageFile = attachment.localMedia.info.isImageAttachment()
                            val isVideoFile = attachment.localMedia.info.mimeType.isMimeTypeVideo()
                            if (isImageFile || isVideoFile) {
                                false
                            } else {
                                val fileSize = attachment.localMedia.info.fileSize ?: 0L
                                maxUploadSize < fileSize
                            }
                        }
                    }
                }
            }
        }

        mediaOptimizationSelectorStates.forEach { mediaOptimizationSelectorState ->
            val videoSizeEstimations = mediaOptimizationSelectorState.videoSizeEstimations.dataOrNull()
            LaunchedEffect(videoSizeEstimations) {
                if (videoSizeEstimations != null) {
                    // Check if the video size estimations are too large for the max upload size
                    displayFileTooLargeError = videoSizeEstimations.none { it.canUpload }
                }
            }
        }

        /** To call along with any change to the attachments: what was prepared is no longer what has to be sent. */
        fun dropPreparedMedia() {
            preprocessMediaJob?.cancel()
            preprocessMediaJob = null
            resetPreparedMedia(sendActionState)
        }

        /** Whether the attachments can be added or removed. */
        fun canChangeAttachments() = isCameraSession &&
            !isDismissing &&
            !isApplyingImageEdits &&
            imageEditorState == null &&
            ongoingSendAttachmentJob.value?.isActive != true &&
            uploadJob?.isActive != true &&
            !sendActionState.value.isSendStarted()

        /** The removed attachment can no longer be restored. */
        fun forgetRemovedAttachment() {
            val removed = removedAttachment ?: return
            removedAttachment = null
            removed.item.editedFile?.safeDelete()
            deleteSources(listOf(removed.item))
        }

        LaunchedEffect(removedAttachment) {
            if (removedAttachment != null) {
                delay(UNDO_DURATION)
                forgetRemovedAttachment()
            }
        }

        val openCamera = if (isCameraSession) {
            rememberCamera { uri ->
                isAddingPhoto = true
                coroutineScope.launch {
                    val localMedia = withContext(dispatchers.io) {
                        localMediaFactory.createFromUri(uri = uri, mimeType = MimeTypes.Jpeg, name = null, formattedFileSize = null)
                    }
                    isAddingPhoto = false
                    if (canChangeAttachments()) {
                        forgetRemovedAttachment()
                        dropPreparedMedia()
                        attachmentsAndEdits = attachmentsAndEdits + AttachmentAndEdits(Attachment.Media(localMedia, isFromCamera = true))
                        currentIndex = attachmentsAndEdits.lastIndex
                    } else {
                        temporaryUriDeleter.delete(uri)
                    }
                }
            }
        } else {
            null
        }

        /** Stops the sending. If it was too late, the state is [SendActionState.Done] and the screen is already closing. */
        suspend fun stopSending() {
            ongoingSendAttachmentJob.value?.cancelAndJoin()
            uploadJob?.cancelAndJoin()
        }

        fun handleEvent(event: AttachmentsPreviewEvent) {
            when (event) {
                is AttachmentsPreviewEvent.SendAttachment -> {
                    val hasFailed = sendActionState.value is SendActionState.Failure
                    val isSending = !hasFailed && (ongoingSendAttachmentJob.value?.isActive == true || uploadJob?.isActive == true)
                    if (isSending || isDismissing || isAddingPhoto || sendActionState.value is SendActionState.Done) return
                    forgetRemovedAttachment()
                    // After a failed preparation, it would still be waiting for the media.
                    ongoingSendAttachmentJob.value?.cancel()
                    ongoingSendAttachmentJob.value = coroutineScope.launch {
                        if (preprocessMediaJob?.isActive != true && sendActionState.value !is SendActionState.Sending.ReadyToUpload) {
                            val configs = mediaOptimizationSelectorStates.map {
                                MediaOptimizationConfig(
                                    compressImages = it.isImageOptimizationEnabled
                                        ?: mediaOptimizationConfigProvider.get().compressImages,
                                    videoCompressionPreset = it.selectedVideoPreset
                                        ?: mediaOptimizationConfigProvider.get().videoCompressionPreset,
                                )
                            }
                            preprocessMediaJob = coroutineScope.launch(dispatchers.io) {
                                preProcessAttachments(
                                    attachments = editedAttachments,
                                    mediaOptimizationConfigs = configs,
                                    displayProgress = true,
                                    into = uploadDirectory,
                                    sendActionState = sendActionState,
                                )
                            }
                        }

                        // If the processing was hidden before, make it visible now
                        if (sendActionState.value is SendActionState.Sending.Processing) {
                            sendActionState.value = SendActionState.Sending.Processing(displayProgress = true)
                        }

                        // Wait until the media is ready to be uploaded
                        val allMediaUploadInfos = observableSendState.firstInstanceOf<SendActionState.Sending.ReadyToUpload>().mediaInfos

                        // Pre-processing is done, send the attachment
                        val caption = markdownTextEditorState.getMessageMarkdown(mentionLinkBuilder)
                            .takeIf { it.isNotEmpty() }

                        // Send the media using the session coroutine scope so it doesn't matter if this screen or the chat one are closed
                        uploadJob = sessionCoroutineScope.launch(dispatchers.io) {
                            if (isCameraSession) {
                                sendOneByOne(
                                    mediaUploadInfos = allMediaUploadInfos,
                                    caption = caption,
                                    sendActionState = sendActionState,
                                    inReplyToEventId = inReplyToEventId.takeUnless { isPartlySent },
                                    onSent = {
                                        val sent = attachmentsAndEdits.first()
                                        isPartlySent = true
                                        markdownTextEditorState.text.update("", true)
                                        markdownTextEditorState.selection = 0..0
                                        // In this order, the index is never out of the list.
                                        currentIndex = (currentIndex - 1).coerceAtLeast(0)
                                        attachmentsAndEdits = attachmentsAndEdits.drop(1)
                                        deleteSources(listOf(sent))
                                    },
                                )
                            } else {
                                sendMedia(
                                    mediaUploadInfos = allMediaUploadInfos,
                                    caption = caption,
                                    sendActionState = sendActionState,
                                    inReplyToEventId = inReplyToEventId,
                                )
                            }

                            // The screen may already be gone, in which case onDispose skipped these.
                            // A failed send keeps its sources so Retry can reuse them.
                            if (sendActionState.value is SendActionState.Done) {
                                deleteSources(attachmentsAndEdits)
                            }
                        }
                    }
                }
                AttachmentsPreviewEvent.CancelAndDismiss,
                AttachmentsPreviewEvent.ConfirmDiscard -> {
                    if (isDismissing) return
                    // These photos are not in the gallery of the device. One is quickly taken again, several are not.
                    if (isCameraSession &&
                        attachmentsAndEdits.size > 1 &&
                        !displayFileTooLargeError &&
                        event != AttachmentsPreviewEvent.ConfirmDiscard
                    ) {
                        displayDiscardConfirmation = true
                        return
                    }
                    isDismissing = true
                    displayDiscardConfirmation = false
                    forgetRemovedAttachment()
                    displayFileTooLargeError = false
                    displayImageEditError = false
                    isApplyingImageEdits = false

                    // Cancel media preprocessing and sending
                    preprocessMediaJob?.cancel()
                    preprocessMediaJob = null
                    coroutineScope.launch {
                        stopSending()
                        if (sendActionState.value is SendActionState.Done) return@launch

                        // Before leaving, as the composer reads its draft when it is back on screen
                        withContext(NonCancellable) {
                            unsentCaption.giveBack(
                                caption = markdownTextEditorState.getMessageMarkdown(mentionLinkBuilder),
                                threadRoot = (timelineMode as? Timeline.Mode.Thread)?.threadRootId,
                            )
                        }

                        // Dismiss the screen
                        dismiss(attachments = attachmentsAndEdits, sendActionState = sendActionState)
                    }
                }
                AttachmentsPreviewEvent.KeepMedia -> {
                    displayDiscardConfirmation = false
                }
                AttachmentsPreviewEvent.AddPhoto -> {
                    if (canChangeAttachments() && !isAddingPhoto && attachmentsAndEdits.size < LeveragersConfig.MAX_PHOTOS_IN_A_ROW) {
                        openCamera?.invoke()
                    }
                }
                is AttachmentsPreviewEvent.RemoveAttachment -> {
                    val item = attachmentsAndEdits.getOrNull(event.index)
                    // The last one is not removed but abandoned, by leaving the screen.
                    if (item == null || attachmentsAndEdits.size == 1 || !canChangeAttachments()) return
                    forgetRemovedAttachment()
                    dropPreparedMedia()
                    // In this order, the index is never out of the list.
                    currentIndex = (if (event.index < currentIndex) currentIndex - 1 else currentIndex)
                        .coerceAtMost(attachmentsAndEdits.lastIndex - 1)
                    attachmentsAndEdits = attachmentsAndEdits.filterIndexed { index, _ -> index != event.index }
                    removedAttachment = RemovedAttachment(item, event.index)
                }
                AttachmentsPreviewEvent.UndoRemoval -> {
                    val removed = removedAttachment
                    if (removed == null || !canChangeAttachments()) return
                    dropPreparedMedia()
                    removedAttachment = null
                    attachmentsAndEdits = attachmentsAndEdits.toMutableList().apply { add(removed.index, removed.item) }
                    currentIndex = removed.index
                }
                AttachmentsPreviewEvent.CancelAndClearSendState -> coroutineScope.launch {
                    // Cancel media sending
                    stopSending()
                    if (sendActionState.value is SendActionState.Done) return@launch

                    // Empty after a failed preparation: there is nothing ready, it has to be done again.
                    val mediaUploadInfoList = sendActionState.value.mediaUploadInfoList()?.takeIf { it.isNotEmpty() }
                    sendActionState.value = if (mediaUploadInfoList != null) {
                        SendActionState.Sending.ReadyToUpload(mediaUploadInfoList)
                    } else {
                        SendActionState.Idle
                    }
                }
                AttachmentsPreviewEvent.OpenImageEditor -> {
                    val currentLocalMedia = (attachmentsAndEdits.getOrNull(currentIndex)?.source as? Attachment.Media)?.localMedia ?: return
                    val resolvedCanEditImage = canEditImage || currentLocalMedia.info.canEditImage()
                    if (resolvedCanEditImage) {
                        preprocessMediaJob?.cancel()
                        preprocessMediaJob = null
                        resetPreparedMedia(sendActionState)
                        imageEditorState = AttachmentImageEditorState(
                            localMedia = currentLocalMedia,
                            edits = attachmentsAndEdits[currentIndex].edits,
                            previewDebug = false,
                        )
                    }
                }
                AttachmentsPreviewEvent.CloseImageEditor -> {
                    imageEditorState = null
                }
                is AttachmentsPreviewEvent.UpdateImageCropRect -> {
                    val pendingState = imageEditorState ?: return
                    imageEditorState = pendingState.copy(
                        edits = pendingState.edits.copy(cropRect = event.cropRect)
                    )
                }
                AttachmentsPreviewEvent.RotateImageToTheLeft -> {
                    val pendingState = imageEditorState ?: return
                    imageEditorState = pendingState.copy(
                        edits = pendingState.edits.rotateAntiClockwise()
                    )
                }
                AttachmentsPreviewEvent.FlipImageHorizontally -> {
                    val pendingState = imageEditorState ?: return
                    imageEditorState = pendingState.copy(
                        edits = pendingState.edits.flipHorizontally()
                    )
                }
                AttachmentsPreviewEvent.FlipImageVertically -> {
                    val pendingState = imageEditorState ?: return
                    imageEditorState = pendingState.copy(
                        edits = pendingState.edits.flipVertically()
                    )
                }
                AttachmentsPreviewEvent.ResetImageEdits -> {
                    imageEditorState = imageEditorState?.copy(
                        edits = AttachmentImageEdits()
                    )
                }
                AttachmentsPreviewEvent.ApplyImageEdits -> {
                    val pendingState = imageEditorState ?: return
                    if (!pendingState.edits.hasChanges) {
                        val current = attachmentsAndEdits[currentIndex]
                        current.editedFile?.safeDelete()
                        // Back to the source: the edited file it was pointing at has just been deleted.
                        attachmentsAndEdits = attachmentsAndEdits.toMutableList().also {
                            it[currentIndex] = AttachmentAndEdits(
                                attachment = current.source,
                                edits = pendingState.edits,
                            )
                        }.toImmutableList()
                        imageEditorState = null
                        resetPreparedMedia(sendActionState)
                        return
                    }
                    isApplyingImageEdits = true
                    displayImageEditError = false
                    coroutineScope.launch {
                        val result = withContext(dispatchers.io) {
                            attachmentImageEditor.exportEdits(
                                localMedia = pendingState.localMedia,
                                edits = pendingState.edits,
                                into = uploadDirectory,
                            )
                        }
                        result.fold(
                            onSuccess = { editedMedia ->
                                val current = attachmentsAndEdits[currentIndex]
                                current.editedFile?.safeDelete()
                                attachmentsAndEdits = attachmentsAndEdits.toMutableList().also {
                                    it[currentIndex] = AttachmentAndEdits(
                                        attachment = Attachment.Media(editedMedia.localMedia),
                                        edits = pendingState.edits,
                                        source = current.source,
                                        editedFile = editedMedia.file,
                                    )
                                }.toImmutableList()
                                imageEditorState = null
                                resetPreparedMedia(sendActionState)
                            },
                            onFailure = {
                                Timber.e(it, "Failed to apply image edits")
                                displayImageEditError = true
                            }
                        )
                        isApplyingImageEdits = false
                    }
                }
                AttachmentsPreviewEvent.ClearImageEditError -> {
                    displayImageEditError = false
                }
                is AttachmentsPreviewEvent.SetCurrentCarouselIndex -> {
                    if (event.index in attachmentsAndEdits.indices) {
                        currentIndex = event.index
                    }
                }
            }
        }

        val cameraSession = if (isCameraSession) {
            CameraSessionState(
                maxPhotos = LeveragersConfig.MAX_PHOTOS_IN_A_ROW,
                canUndoRemoval = removedAttachment != null,
                displayDiscardConfirmation = displayDiscardConfirmation,
            )
        } else {
            null
        }

        return AttachmentsPreviewState(
            attachments = editedAttachments,
            imageEditorState = imageEditorState,
            canEditImage = canEditImage,
            isApplyingImageEdits = isApplyingImageEdits,
            displayImageEditError = displayImageEditError,
            sendActionState = sendActionState.value,
            textEditorState = textEditorState,
            mediaOptimizationSelectorState = mediaOptimizationSelectorStates[currentIndex],
            displayFileTooLargeError = displayFileTooLargeError,
            currentIndex = currentIndex,
            cameraSession = cameraSession,
            eventSink = ::handleEvent,
        )
    }

    /**
     * Returns what opens the camera, asking for the permission first if it is no longer granted.
     * [onPhoto] is not called when the camera is closed without a photo.
     */
    @Composable
    private fun rememberCamera(onPhoto: (Uri) -> Unit): () -> Unit {
        val permissionState = cameraPermissionPresenter.present()
        val picker = pickerProvider.registerCameraPhotoPicker { uri -> uri?.let(onPhoto) }
        var isWaitingForPermission by remember { mutableStateOf(false) }
        LaunchedEffect(permissionState.permissionGranted) {
            if (permissionState.permissionGranted && isWaitingForPermission) {
                isWaitingForPermission = false
                picker.launch()
            }
        }
        return {
            if (permissionState.permissionGranted) {
                picker.launch()
            } else {
                isWaitingForPermission = true
                permissionState.eventSink(PermissionsEvent.RequestPermissions)
            }
        }
    }

    private suspend fun getAutoPreprocessMediaOptimizationConfig(
        mediaAttachment: Attachment.Media,
        mediaOptimizationSelectorState: MediaOptimizationSelectorState,
    ): MediaOptimizationConfig {
        return if (mediaAttachment.sendAsFile) {
            // If we're sending the media as a file, we can skip image compression and we should select the highest video compression preset that still fits
            // the upload limit (if the estimations are available)
            val videoCompressionPreset = videoCompressionPresetSelector.selectBestVideoPreset(
                expectedVideoPreset = VideoCompressionPreset.HIGH,
                videoSizeEstimations = mediaOptimizationSelectorState.videoSizeEstimations,
            ).dataOrNull() ?: VideoCompressionPreset.HIGH

            MediaOptimizationConfig(
                compressImages = false,
                videoCompressionPreset = videoCompressionPreset,
            )
        } else {
            MediaOptimizationConfig(
                compressImages = mediaOptimizationSelectorState.isImageOptimizationEnabled
                    ?: mediaOptimizationConfigProvider.get().compressImages,
                videoCompressionPreset = mediaOptimizationSelectorState.selectedVideoPreset
                    ?: mediaOptimizationConfigProvider.get().videoCompressionPreset,
            )
        }
    }

    private suspend fun preProcessAttachments(
        attachments: List<Attachment>,
        mediaOptimizationConfigs: List<MediaOptimizationConfig>,
        displayProgress: Boolean,
        into: TempDirectory,
        sendActionState: MutableState<SendActionState>,
    ) {
        sendActionState.value = SendActionState.Sending.Processing(displayProgress = displayProgress)
        val mediaUploadInfos = mutableListOf<MediaUploadInfo>()
        attachments.forEachIndexed { index, attachment ->
            when (attachment) {
                is Attachment.Media -> {
                    mediaSender.preProcessMedia(
                        uri = attachment.localMedia.uri,
                        into = into.newChild(),
                        mimeType = attachment.localMedia.info.mimeType,
                        // An attachment which has just been added may not have its own configuration yet.
                        mediaOptimizationConfig = mediaOptimizationConfigs.getOrNull(index) ?: mediaOptimizationConfigProvider.get(),
                    ).fold(
                        onSuccess = { mediaUploadInfo ->
                            Timber.d("Media ${mediaUploadInfo.file.path.orEmpty().hash()} finished processing")
                            mediaUploadInfos.add(mediaUploadInfo)
                        },
                        onFailure = {
                            Timber.e(it, "Failed to pre-process media")
                            if (it is CancellationException) {
                                throw it
                            } else {
                                sendActionState.value = SendActionState.Failure(it, emptyList())
                                return
                            }
                        }
                    )
                }
            }
        }
        // The attachments may have changed in the meantime.
        currentCoroutineContext().ensureActive()
        sendActionState.value = SendActionState.Sending.ReadyToUpload(mediaUploadInfos)
    }

    /** Releases the sources, and not their edited versions: only the sources can be temporary files of the device. */
    private fun deleteSources(items: List<AttachmentAndEdits>) {
        for (item in items) {
            when (val source = item.source) {
                is Attachment.Media -> temporaryUriDeleter.delete(source.localMedia.uri)
            }
        }
    }

    /** Leaves the screen, releasing the sources it was given; its own files go with the directory. */
    private fun dismiss(
        attachments: List<AttachmentAndEdits>,
        sendActionState: MutableState<SendActionState>,
    ) {
        deleteSources(attachments)
        sendActionState.value = SendActionState.Done
        onDoneListener()
    }

    private fun resetPreparedMedia(sendActionState: MutableState<SendActionState>) {
        sendActionState.value = SendActionState.Idle
    }

    private suspend fun sendMedia(
        mediaUploadInfos: List<MediaUploadInfo>,
        caption: String?,
        sendActionState: MutableState<SendActionState>,
        inReplyToEventId: EventId?,
    ) = runCatchingExceptions {
        if (mediaUploadInfos.size == 1) {
            sendActionState.value = SendActionState.Sending.Uploading(mediaUploadInfos)
            mediaSender.sendPreProcessedMedia(
                mediaUploadInfo = mediaUploadInfos.first(),
                caption = caption,
                formattedCaption = null,
                inReplyToEventId = inReplyToEventId,
            ).getOrThrow()
        } else {
            sendActionState.value = SendActionState.Sending.Uploading(mediaUploadInfos)
            mediaSender.sendGallery(
                mediaUploadInfos = mediaUploadInfos,
                caption = caption,
                formattedCaption = null,
                inReplyToEventId = inReplyToEventId,
            ).getOrThrow()
        }
    }.fold(
        onSuccess = {
            sendActionState.value = SendActionState.Done
            onDoneListener()
        },
        onFailure = { error ->
            Timber.e(error, "Failed to send attachment")
            if (error is CancellationException) {
                throw error
            } else {
                sendActionState.value = SendActionState.Failure(error, mediaUploadInfos)
            }
        }
    )

    /**
     * Sends each media as a message of its own, in order. The first one carries the caption and the reply.
     *
     * After each of them but the last, [onSent] takes it off the screen and the state only keeps the following ones, so that
     * trying again after a failure sends nothing twice.
     */
    private suspend fun sendOneByOne(
        mediaUploadInfos: List<MediaUploadInfo>,
        caption: String?,
        sendActionState: MutableState<SendActionState>,
        inReplyToEventId: EventId?,
        onSent: () -> Unit,
    ) {
        sendActionState.value = SendActionState.Sending.Uploading(mediaUploadInfos)
        mediaUploadInfos.forEachIndexed { index, mediaUploadInfo ->
            currentCoroutineContext().ensureActive()
            runCatchingExceptions {
                mediaSender.sendPreProcessedMedia(
                    mediaUploadInfo = mediaUploadInfo,
                    caption = caption.takeIf { index == 0 },
                    formattedCaption = null,
                    inReplyToEventId = inReplyToEventId.takeIf { index == 0 },
                ).getOrThrow()
            }.onFailure { error ->
                Timber.e(error, "Failed to send attachment ${index + 1} of ${mediaUploadInfos.size}")
                sendActionState.value = SendActionState.Failure(error, mediaUploadInfos.drop(index))
                return
            }
            if (index < mediaUploadInfos.lastIndex) {
                // Even when it is cancelled: this one has left.
                withContext(NonCancellable + dispatchers.main) {
                    onSent()
                    sendActionState.value = SendActionState.Sending.Uploading(mediaUploadInfos.drop(index + 1))
                }
            }
        }
        sendActionState.value = SendActionState.Done
        onDoneListener()
    }

    companion object {
        /** How long a removed attachment can be restored. */
        private val UNDO_DURATION = 6.seconds

        /** Only keeps the sources: the edited versions are temporary files of the screen. */
        private val attachmentsSaver: Saver<List<AttachmentAndEdits>, Any> = listSaver(
            save = { items -> items.map { it.source } },
            restore = { sources -> sources.map { AttachmentAndEdits(it) } },
        )
    }
}

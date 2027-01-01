/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview

import io.element.android.features.messages.impl.attachments.preview.imageeditor.NormalizedCropRect

sealed interface AttachmentsPreviewEvent {
    data object SendAttachment : AttachmentsPreviewEvent
    data object CancelAndDismiss : AttachmentsPreviewEvent
    data object CancelAndClearSendState : AttachmentsPreviewEvent
    data object OpenImageEditor : AttachmentsPreviewEvent
    data object CloseImageEditor : AttachmentsPreviewEvent
    data object RotateImageToTheLeft : AttachmentsPreviewEvent
    data object FlipImageHorizontally : AttachmentsPreviewEvent
    data object FlipImageVertically : AttachmentsPreviewEvent
    data object ApplyImageEdits : AttachmentsPreviewEvent
    data object ResetImageEdits : AttachmentsPreviewEvent
    data class UpdateImageCropRect(val cropRect: NormalizedCropRect) : AttachmentsPreviewEvent
    data object ClearImageEditError : AttachmentsPreviewEvent
    data class SetCurrentCarouselIndex(val index: Int) : AttachmentsPreviewEvent

    /** Opens the camera to add a photo to the ones which are about to be sent. */
    data object AddPhoto : AttachmentsPreviewEvent
    data class RemoveAttachment(val index: Int) : AttachmentsPreviewEvent
    data object UndoRemoval : AttachmentsPreviewEvent

    /** Leaves the screen without asking, as opposed to [CancelAndDismiss]. */
    data object ConfirmDiscard : AttachmentsPreviewEvent
    data object KeepMedia : AttachmentsPreviewEvent
}

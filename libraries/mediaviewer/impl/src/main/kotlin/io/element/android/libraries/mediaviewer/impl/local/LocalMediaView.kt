/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.mediaviewer.impl.local

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.element.android.appconfig.LeveragersConfig
import io.element.android.features.viewfolder.api.TextFileViewer
import io.element.android.libraries.audio.api.AudioFocus
import io.element.android.libraries.core.mimetype.MimeTypes
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeAudio
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeImage
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.mediaviewer.api.MediaInfo
import io.element.android.libraries.mediaviewer.api.local.LocalMedia
import io.element.android.libraries.mediaviewer.impl.local.audio.MediaAudioView
import io.element.android.libraries.mediaviewer.impl.local.document.FormattedDocument
import io.element.android.libraries.mediaviewer.impl.local.document.FormattedDocumentParser
import io.element.android.libraries.mediaviewer.impl.local.document.FormattedDocumentView
import io.element.android.libraries.mediaviewer.impl.local.file.MediaFileView
import io.element.android.libraries.mediaviewer.impl.local.image.MediaImageView
import io.element.android.libraries.mediaviewer.impl.local.pdf.MediaPdfView
import io.element.android.libraries.mediaviewer.impl.local.txt.TextFileView
import io.element.android.libraries.mediaviewer.impl.local.video.MediaVideoView

@Composable
fun LocalMediaView(
    localMedia: LocalMedia?,
    bottomPaddingInPixels: Int,
    audioFocus: AudioFocus?,
    onClick: () -> Unit,
    onOpenWith: (() -> Unit)?,
    textFileViewer: TextFileViewer,
    forPreview: Boolean,
    modifier: Modifier = Modifier,
    isDisplayed: Boolean = true,
    isUserSelected: Boolean = false,
    localMediaViewState: LocalMediaViewState = rememberLocalMediaViewState(),
    mediaInfo: MediaInfo? = localMedia?.info,
    formattedDocumentParser: FormattedDocumentParser? = null,
) {
    // Leveragers: Markdown files shown formatted, as in the iOS app.
    val documentKind = mediaInfo?.filename
        ?.takeIf { LeveragersConfig.HAS_FORMATTED_DOCUMENTS && formattedDocumentParser != null }
        ?.let(FormattedDocument.Kind::of)
    if (documentKind != null && formattedDocumentParser != null) {
        FormattedDocumentView(
            localMedia = localMedia,
            kind = documentKind,
            parser = formattedDocumentParser,
            bottomPaddingInPixels = bottomPaddingInPixels,
            modifier = modifier,
            fallback = { fallbackModifier ->
                ElementLocalMediaView(
                    localMedia = localMedia,
                    bottomPaddingInPixels = bottomPaddingInPixels,
                    audioFocus = audioFocus,
                    onClick = onClick,
                    onOpenWith = onOpenWith,
                    textFileViewer = textFileViewer,
                    forPreview = forPreview,
                    isDisplayed = isDisplayed,
                    isUserSelected = isUserSelected,
                    localMediaViewState = localMediaViewState,
                    mediaInfo = mediaInfo,
                    modifier = fallbackModifier,
                )
            },
        )
    } else {
        ElementLocalMediaView(
            localMedia = localMedia,
            bottomPaddingInPixels = bottomPaddingInPixels,
            audioFocus = audioFocus,
            onClick = onClick,
            onOpenWith = onOpenWith,
            textFileViewer = textFileViewer,
            forPreview = forPreview,
            isDisplayed = isDisplayed,
            isUserSelected = isUserSelected,
            localMediaViewState = localMediaViewState,
            mediaInfo = mediaInfo,
            modifier = modifier,
        )
    }
}

@Composable
private fun ElementLocalMediaView(
    localMedia: LocalMedia?,
    bottomPaddingInPixels: Int,
    audioFocus: AudioFocus?,
    onClick: () -> Unit,
    onOpenWith: (() -> Unit)?,
    textFileViewer: TextFileViewer,
    forPreview: Boolean,
    isDisplayed: Boolean,
    isUserSelected: Boolean,
    localMediaViewState: LocalMediaViewState,
    mediaInfo: MediaInfo?,
    modifier: Modifier = Modifier,
) {
    val mimeType = mediaInfo?.mimeType
    when {
        mimeType.isMimeTypeImage() -> MediaImageView(
            localMediaViewState = localMediaViewState,
            localMedia = localMedia,
            modifier = modifier,
            forPreview = forPreview,
            onClick = onClick,
        )
        mimeType.isMimeTypeVideo() -> MediaVideoView(
            isDisplayed = isDisplayed,
            localMediaViewState = localMediaViewState,
            bottomPaddingInPixels = bottomPaddingInPixels,
            localMedia = localMedia,
            autoplay = isUserSelected,
            audioFocus = audioFocus,
            forPreview = forPreview,
            modifier = modifier,
        )
        mimeType == MimeTypes.PlainText || mimeType == MimeTypes.Json -> TextFileView(
            localMedia = localMedia,
            textFileViewer = textFileViewer,
            modifier = modifier,
        )
        mimeType == MimeTypes.Pdf -> MediaPdfView(
            localMediaViewState = localMediaViewState,
            localMedia = localMedia,
            modifier = modifier,
            onClick = onClick,
        )
        mimeType.isMimeTypeAudio() -> MediaAudioView(
            isDisplayed = isDisplayed,
            localMediaViewState = localMediaViewState,
            bottomPaddingInPixels = bottomPaddingInPixels,
            localMedia = localMedia,
            info = mediaInfo,
            audioFocus = audioFocus,
            modifier = modifier,
        )
        else -> MediaFileView(
            localMediaViewState = localMediaViewState,
            uri = localMedia?.uri,
            info = mediaInfo,
            modifier = modifier,
            onOpenWith = onOpenWith,
        )
    }
}

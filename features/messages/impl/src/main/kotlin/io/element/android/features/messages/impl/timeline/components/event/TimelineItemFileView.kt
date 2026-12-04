/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.components.event

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.appconfig.LeveragersConfig
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.timeline.model.event.LeveragersFileType
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemFileContentPreviewParam
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationValue
import io.element.android.libraries.ui.common.layout.ContentAvoidingLayoutData
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * https://www.figma.com/design/G1xy0HDZKJf5TCRFmKb5d5/Compound-Android-Components?node-id=2019-6477&t=2yr7kvVEdtsP4p26-4
 */
@Composable
fun TimelineItemFileView(
    content: TimelineItemFileContent,
    onContentLayoutChange: (ContentAvoidingLayoutData) -> Unit,
    contentValidationValue: ContentValidationValue,
    modifier: Modifier = Modifier,
) {
    // Leveragers: a file card as on Element Web, every card as wide as a full bubble (450 dp at most).
    val fileType = if (LeveragersConfig.HAS_WEB_FILE_CARD) LeveragersFileType.from(content.filename, content.mimeType) else null
    val attachmentModifier = if (LeveragersConfig.HAS_WEB_FILE_CARD) modifier.widthIn(max = 450.dp).fillMaxWidth() else modifier
    if (fileType != null) {
        LeveragersFileCard(
            fileType = fileType,
            filename = content.filename,
            fileSize = content.formattedFileSize.takeIf { content.fileSize != null },
            isLoading = !contentValidationValue.isValidated(),
            onContentLayoutChange = onContentLayoutChange,
            modifier = attachmentModifier,
        )
    } else {
        TimelineItemAttachmentView(
            icon = CompoundIcons.Attachment(),
            iconContentDescription = stringResource(CommonStrings.common_file),
            filename = content.filename,
            fileExtensionAndSize = content.fileExtensionAndSize,
            onContentLayoutChange = onContentLayoutChange,
            modifier = attachmentModifier,
            contentValidationValue = contentValidationValue,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun TimelineItemFileViewPreview(@PreviewParameter(TimelineItemFileContentPreviewParam::class) content: TimelineItemFileContent) {
    ElementTimelineItemPreview {
        TimelineItemFileView(
            content,
            onContentLayoutChange = {},
            contentValidationValue = ContentValidationValue.Valid,
        )
    }
}

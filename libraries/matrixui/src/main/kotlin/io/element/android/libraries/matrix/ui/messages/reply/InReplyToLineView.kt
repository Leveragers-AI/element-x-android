/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.ui.messages.reply

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.PlaceholderAtom
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.matrix.ui.R
import io.element.android.libraries.matrix.ui.components.AttachmentThumbnail
import io.element.android.libraries.matrix.ui.media.contentvalidation.ContentValidationValue
import io.element.android.libraries.ui.strings.CommonStrings

/** Leveragers: the message replied to on a single line, for the floating composer; [InReplyToView] is the one of Element. */
@Composable
fun InReplyToLineView(
    inReplyTo: InReplyToDetails,
    hideImage: Boolean,
    contentValidationValue: ContentValidationValue,
    modifier: Modifier = Modifier,
) {
    when (inReplyTo) {
        is InReplyToDetails.Ready -> when (contentValidationValue) {
            ContentValidationValue.Valid -> ReadyLine(inReplyTo, hideImage, modifier)
            ContentValidationValue.Invalid -> ErrorLine(stringResource(CommonStrings.content_scanner_unsafe_title), modifier)
            is ContentValidationValue.UnrecoverableError -> ErrorLine(stringResource(R.string.content_scanner_not_found_title), modifier)
            ContentValidationValue.Loading,
            ContentValidationValue.Unknown -> LoadingLine(modifier)
        }
        is InReplyToDetails.Error -> ErrorLine(stringResource(CommonStrings.error_message_not_found), modifier)
        is InReplyToDetails.Loading -> LoadingLine(modifier)
    }
}

@Composable
private fun ReadyLine(
    inReplyTo: InReplyToDetails.Ready,
    hideImage: Boolean,
    modifier: Modifier = Modifier,
) {
    val metadata = inReplyTo.metadata(hideImage)
    val preview = when (metadata) {
        InReplyToMetadata.Redacted -> stringResource(CommonStrings.common_message_removed)
        InReplyToMetadata.UnableToDecrypt -> stringResource(CommonStrings.common_waiting_for_decryption_key)
        is InReplyToMetadata.Text -> metadata.text
        is InReplyToMetadata.Thumbnail -> metadata.text
        null -> ""
    }
        // Add a limit to the text length to avoid a crash in Compose
        .toSafeLength()
        .lines()
        .filter { it.isNotBlank() }
        .joinToString(" ") { it.trim() }
    val senderName = inReplyTo.senderProfile.getDisambiguatedDisplayName(inReplyTo.senderId)
    val description = stringResource(CommonStrings.common_in_reply_to, senderName) + ", " + preview
    Line(
        text = buildAnnotatedString {
            withStyle(ElementTheme.typography.fontBodySmMedium.toSpanStyle().copy(color = ElementTheme.colors.textPrimary)) {
                append(senderName)
            }
            append("  $preview")
        },
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
    ) {
        when (metadata) {
            is InReplyToMetadata.Thumbnail -> AttachmentThumbnail(
                info = metadata.attachmentThumbnailInfo,
                backgroundColor = ElementTheme.colors.bgSubtlePrimary,
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
            InReplyToMetadata.Redacted -> LineIcon(CompoundIcons.Delete())
            InReplyToMetadata.UnableToDecrypt -> LineIcon(CompoundIcons.Time())
            is InReplyToMetadata.Text,
            null -> Unit
        }
    }
}

@Composable
private fun ErrorLine(text: String, modifier: Modifier = Modifier) {
    Line(text = AnnotatedString(text), modifier = modifier, color = ElementTheme.colors.textCriticalPrimary) {
        LineIcon(CompoundIcons.Error(), tint = ElementTheme.colors.iconCriticalPrimary)
    }
}

@Composable
private fun LoadingLine(modifier: Modifier = Modifier) {
    // As high as the text to come.
    Line(text = AnnotatedString(" "), modifier = modifier) {
        PlaceholderAtom(width = 60.dp, height = 10.dp)
        PlaceholderAtom(width = 140.dp, height = 10.dp)
    }
}

@Composable
private fun Line(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = ElementTheme.colors.textSecondary,
    leadingContent: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leadingContent()
        Text(
            text = text,
            style = ElementTheme.typography.fontBodySmRegular,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LineIcon(imageVector: ImageVector, tint: Color = ElementTheme.colors.iconSecondary) {
    Icon(
        modifier = Modifier.size(16.dp),
        imageVector = imageVector,
        contentDescription = null,
        tint = tint,
    )
}

@PreviewsDayNight
@Composable
internal fun InReplyToLineViewPreview() = ElementPreview {
    Column(
        modifier = Modifier.padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        InReplyToDetailsPreviewParam().values.forEach {
            InReplyToLineView(inReplyTo = it, hideImage = false, contentValidationValue = ContentValidationValue.Valid)
        }
        listOf(ContentValidationValue.Loading, ContentValidationValue.Invalid).forEach {
            InReplyToLineView(inReplyTo = InReplyToDetailsPreviewParam().values.first(), hideImage = false, contentValidationValue = it)
        }
    }
}

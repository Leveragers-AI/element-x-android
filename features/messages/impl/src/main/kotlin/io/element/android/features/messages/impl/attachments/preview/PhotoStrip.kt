/*
 * Copyright (c) 2027 Leveragers.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.attachments.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.attachments.Attachment
import io.element.android.libraries.core.mimetype.MimeTypes.isMimeTypeVideo
import io.element.android.libraries.designsystem.preview.ElementPreviewDark
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

private val thumbnailSize = 56.dp
private val thumbnailShape = RoundedCornerShape(12.dp)

/**
 * Leveragers: the photos taken one after the other, under the one which is displayed.
 *
 * With a single photo there is nothing to choose from: only a button to add another one.
 */
@Composable
internal fun PhotoStrip(
    attachments: ImmutableList<Attachment>,
    currentIndex: Int,
    maxPhotos: Int,
    canUndoRemoval: Boolean,
    onAddClick: () -> Unit,
    onSelect: (Int) -> Unit,
    onRemoveClick: (Int) -> Unit,
    onUndoClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgCanvasDefault),
    ) {
        if (canUndoRemoval) {
            RemovedBanner(onUndoClick = onUndoClick)
        }
        if (attachments.size == 1) {
            AddPhotoButton(
                onClick = onAddClick,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            Thumbnails(
                attachments = attachments,
                currentIndex = currentIndex,
                maxPhotos = maxPhotos,
                onAddClick = onAddClick,
                onSelect = onSelect,
                onRemoveClick = onRemoveClick,
            )
        }
    }
}

@Composable
private fun Thumbnails(
    attachments: ImmutableList<Attachment>,
    currentIndex: Int,
    maxPhotos: Int,
    onAddClick: () -> Unit,
    onSelect: (Int) -> Unit,
    onRemoveClick: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(currentIndex, attachments.size) {
        // The last photo comes with what follows it, to add another one.
        val isLast = currentIndex == attachments.lastIndex
        listState.animateScrollToItem(if (isLast) attachments.size else currentIndex)
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(attachments) { index, attachment ->
            Thumbnail(
                attachment = attachment,
                index = index,
                count = attachments.size,
                isSelected = index == currentIndex,
                onClick = { if (index == currentIndex) onRemoveClick(index) else onSelect(index) },
            )
        }
        item {
            if (attachments.size < maxPhotos) {
                AddPhotoTile(onClick = onAddClick)
            } else {
                Text(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    text = stringResource(R.string.leveragers_media_preview_limit_reached, maxPhotos),
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
        }
    }
}

/** A tap displays the photo; a tap on the displayed one, which shows a bin, removes it. */
@Composable
private fun Thumbnail(
    attachment: Attachment,
    index: Int,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val position = stringResource(R.string.screen_media_upload_preview_item_count, index + 1, count)
    Box(
        modifier = Modifier
            .size(thumbnailSize)
            .alpha(if (isSelected) 1f else 0.7f)
            .clip(thumbnailShape)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .then(
                if (isSelected) Modifier.border(2.dp, ElementTheme.colors.iconPrimary, thumbnailShape) else Modifier
            )
            .clickable(
                onClickLabel = if (isSelected) stringResource(CommonStrings.action_remove) else null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                contentDescription = position
                selected = isSelected
            },
        contentAlignment = Alignment.Center,
    ) {
        when (attachment) {
            is Attachment.Media -> if (attachment.localMedia.info.mimeType.isMimeTypeVideo()) {
                if (!isSelected) {
                    Icon(
                        imageVector = CompoundIcons.PlaySolid(),
                        contentDescription = null,
                        tint = ElementTheme.colors.iconPrimary,
                    )
                }
            } else {
                AsyncImage(
                    modifier = Modifier.fillMaxSize(),
                    model = attachment.localMedia.uri,
                    contentScale = ContentScale.Crop,
                    contentDescription = null,
                )
            }
        }
        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = CompoundIcons.Delete(),
                    contentDescription = null,
                    tint = Color.White,
                )
            }
        }
    }
}

@Composable
private fun AddPhotoTile(
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(thumbnailSize)
            .clip(thumbnailShape)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CompoundIcons.Plus(),
            contentDescription = stringResource(R.string.leveragers_media_preview_add_photo),
            tint = ElementTheme.colors.iconPrimary,
        )
    }
}

@Composable
private fun AddPhotoButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .background(ElementTheme.colors.bgSubtleSecondary)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 12.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(20.dp),
            imageVector = CompoundIcons.Plus(),
            contentDescription = null,
            tint = ElementTheme.colors.iconPrimary,
        )
        Text(
            text = stringResource(R.string.leveragers_media_preview_add_photo),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
        )
    }
}

@Composable
private fun RemovedBanner(
    onUndoClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            text = stringResource(R.string.leveragers_media_preview_removed),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
        TextButton(
            text = stringResource(CommonStrings.action_undo),
            size = ButtonSize.Small,
            onClick = onUndoClick,
        )
    }
}

/** How many photos will leave at once. Not read aloud: each thumbnail already tells it. */
@Composable
internal fun SendCountBadge(
    count: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clearAndSetSemantics { }
            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
            .background(ElementTheme.colors.iconPrimary, CircleShape)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = count.toString(),
            style = ElementTheme.typography.fontBodyXsMedium,
            color = ElementTheme.colors.bgCanvasDefault,
        )
    }
}

// Only preview in dark, dark theme is forced on the Node.
@Preview
@Composable
internal fun PhotoStripPreview() = ElementPreviewDark {
    val photos = anAttachmentsPreviewGalleryState().attachments
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(1, 3, 10).forEach { count ->
            PhotoStrip(
                attachments = List(count) { photos[it % photos.size] }.toImmutableList(),
                currentIndex = count - 1,
                maxPhotos = 10,
                canUndoRemoval = count == 3,
                onAddClick = {},
                onSelect = {},
                onRemoveClick = {},
                onUndoClick = {},
            )
        }
    }
}

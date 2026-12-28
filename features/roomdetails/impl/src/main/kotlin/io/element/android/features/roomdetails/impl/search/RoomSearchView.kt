/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.roomdetails.impl.R
import io.element.android.libraries.designsystem.atomic.molecules.IconTitleSubtitleMolecule
import io.element.android.libraries.designsystem.components.BigIcon
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.text.roundToPx
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.ModalBottomSheet
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.SearchField
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.theme.components.hide
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.ui.components.AttachmentThumbnail
import io.element.android.libraries.matrix.ui.components.AttachmentThumbnailInfo
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.flow.first

@Composable
fun RoomSearchView(
    state: RoomSearchState,
    onBackClick: () -> Unit,
    onMessageClick: (EventId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val lazyListState = rememberLazyListState()
    var showHistoryLimit by rememberSaveable { mutableStateOf(false) }

    ReachedBottomEffect(lazyListState, state)
    LaunchedEffect(lazyListState.isScrollInProgress) {
        if (lazyListState.isScrollInProgress) focusManager.clearFocus()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            RoomSearchTopBar(state = state, onBackClick = onBackClick)
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                // Keep the end of the list and its button above the keyboard.
                .imePadding(),
            state = lazyListState,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (state.queryState.text.isBlank()) {
                item {
                    IconTitleSubtitleMolecule(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        title = stringResource(R.string.leveragers_room_search_empty_state_title),
                        subTitle = stringResource(R.string.leveragers_room_search_empty_state_message),
                        iconStyle = BigIcon.Style.Default(CompoundIcons.Search()),
                    )
                }
            } else {
                itemsIndexed(
                    items = state.messages,
                    key = { _, message -> message.eventId.value },
                ) { index, message ->
                    RoomSearchMessageRow(
                        message = message,
                        onClick = {
                            focusManager.clearFocus()
                            onMessageClick(message.eventId)
                        },
                    )
                    if (index != state.messages.lastIndex) {
                        HorizontalDivider()
                    }
                }
                item {
                    RoomSearchFooter(state = state, onLearnMoreClick = { showHistoryLimit = true })
                }
            }
        }
    }

    if (showHistoryLimit) {
        HistoryLimitBottomSheet(onDismiss = { showHistoryLimit = false })
    }
}

@Composable
private fun ReachedBottomEffect(lazyListState: LazyListState, state: RoomSearchState) {
    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = lazyListState.layoutInfo
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisibleIndex >= layoutInfo.totalItemsCount - 1
        }
    }
    LaunchedEffect(isAtBottom, state.status, state.messages.size) {
        if (isAtBottom && state.status == RoomSearchStatus.Idle && state.messages.isNotEmpty()) {
            state.eventSink(RoomSearchEvent.ReachedBottom)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoomSearchTopBar(
    state: RoomSearchState,
    onBackClick: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val searchLabel = stringResource(CommonStrings.action_search)
    Column {
        TopAppBar(
            navigationIcon = { BackButton(onClick = onBackClick) },
            titleStr = stringResource(R.string.leveragers_room_search_title),
        )
        SearchField(
            state = state.queryState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focusRequester)
                .semantics { contentDescription = searchLabel },
            placeholder = searchLabel,
        )
    }
    LaunchedEffect(Unit) {
        // A search picked up again shows its results rather than the keyboard.
        if (state.queryState.text.isEmpty()) focusRequester.requestFocus()
    }
}

@Composable
private fun RoomSearchFooter(
    state: RoomSearchState,
    onLearnMoreClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (state.status) {
            RoomSearchStatus.Idle -> Unit
            RoomSearchStatus.Searching -> CircularProgressIndicator()
            RoomSearchStatus.Paused -> {
                if (state.messages.isEmpty()) {
                    FooterText(stringResource(R.string.leveragers_room_search_nothing_yet))
                }
                OutlinedButton(
                    text = stringResource(R.string.leveragers_room_search_further),
                    size = ButtonSize.Medium,
                    onClick = { state.eventSink(RoomSearchEvent.SearchFurther) },
                )
            }
            RoomSearchStatus.Finished -> if (state.messages.isEmpty()) {
                IconTitleSubtitleMolecule(
                    modifier = Modifier.padding(16.dp),
                    title = stringResource(R.string.leveragers_room_search_no_results_title),
                    subTitle = stringResource(R.string.leveragers_room_search_no_results_message, state.queryState.text.toString().trim()),
                    iconStyle = BigIcon.Style.Default(CompoundIcons.Search()),
                )
                TextButton(
                    text = stringResource(CommonStrings.action_learn_more),
                    onClick = onLearnMoreClick,
                )
            }
            RoomSearchStatus.Failed -> {
                FooterText(stringResource(CommonStrings.error_unknown))
                OutlinedButton(
                    text = stringResource(CommonStrings.action_retry),
                    size = ButtonSize.Medium,
                    onClick = { state.eventSink(RoomSearchEvent.SearchFurther) },
                )
            }
        }
    }
}

@Composable
private fun FooterText(text: String) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun RoomSearchMessageRow(
    message: RoomSearchMessage,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(avatarData = message.senderAvatar, avatarType = AvatarType.User)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = if (message.isOwn) stringResource(CommonStrings.common_you) else message.senderName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = ElementTheme.typography.fontBodyLgMedium,
                    color = ElementTheme.colors.textPrimary,
                )
                Text(
                    text = message.formattedTimestamp,
                    maxLines = 1,
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            if (!message.body.isNullOrBlank()) {
                Text(
                    text = message.body,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            message.file?.let { RoomSearchFileRow(it) }
        }
    }
}

@Composable
private fun RoomSearchFileRow(file: RoomSearchFile) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgSubtleSecondary, shape = RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AttachmentThumbnail(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(4.dp)),
            info = AttachmentThumbnailInfo(
                type = file.thumbnailType,
                thumbnailSource = file.thumbnailSource,
                textContent = null,
                blurHash = file.blurhash,
            ),
            thumbnailSize = 36.dp.roundToPx().toLong(),
            backgroundColor = ElementTheme.colors.bgCanvasDefault,
        )
        Column {
            Text(
                text = file.name,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                style = ElementTheme.typography.fontBodyLgRegular,
                color = ElementTheme.colors.textPrimary,
            )
            file.formattedSize?.let {
                Text(
                    text = it,
                    maxLines = 1,
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun HistoryLimitBottomSheet(onDismiss: () -> Unit) {
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val isImeVisible by rememberUpdatedState(WindowInsets.isImeVisible)
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    LaunchedEffect(Unit) {
        // The keyboard would push the sheet up.
        focusManager.clearFocus(force = true)
        snapshotFlow { isImeVisible }.first { !it }
        sheetState.expand()
    }
    ModalBottomSheet(
        onDismissRequest = { sheetState.hide(coroutineScope) { onDismiss() } },
        sheetState = sheetState,
        scrollable = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
        ) {
            IconTitleSubtitleMolecule(
                title = stringResource(R.string.leveragers_room_search_history_limit_title),
                subTitle = stringResource(R.string.leveragers_room_search_history_limit_message),
                iconStyle = BigIcon.Style.Default(CompoundIcons.Info()),
            )
            Spacer(modifier = Modifier.height(40.dp))
            Button(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(CommonStrings.action_got_it),
                onClick = { sheetState.hide(coroutineScope) { onDismiss() } },
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun RoomSearchViewPreview(@PreviewParameter(RoomSearchStatePreviewParam::class) state: RoomSearchState) = ElementPreview {
    RoomSearchView(
        state = state,
        onBackClick = {},
        onMessageClick = {},
    )
}

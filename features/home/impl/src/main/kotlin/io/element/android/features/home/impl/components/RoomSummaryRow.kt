/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.Absolute.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.element.android.appconfig.LeveragersConfig
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.features.home.impl.model.LatestEvent
import io.element.android.features.home.impl.model.RoomListRoomSummary
import io.element.android.features.home.impl.model.RoomListRoomSummaryPreviewParam
import io.element.android.features.home.impl.model.RoomSummaryDisplayType
import io.element.android.features.home.impl.roomlist.RoomListEvent
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.atomic.molecules.InviteButtonsRowMolecule
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.leveragers.LocalSidePanel
import io.element.android.libraries.designsystem.leveragers.SentenceTransition
import io.element.android.libraries.designsystem.leveragers.TypingDots
import io.element.android.libraries.designsystem.leveragers.sentenceVisibility
import io.element.android.libraries.designsystem.modifiers.onKeyboardContextMenuAction
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.roomListRoomMessage
import io.element.android.libraries.designsystem.theme.roomListRoomMessageDate
import io.element.android.libraries.designsystem.theme.roomListRoomName
import io.element.android.libraries.matrix.api.notification.CallIntent
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.user.DisplayedStatus
import io.element.android.libraries.matrix.ui.components.DisplayNameWithStatus
import io.element.android.libraries.matrix.ui.components.InviteSenderView
import io.element.android.libraries.matrix.ui.model.InviteSender
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.toImmutableList
import timber.log.Timber

internal val minHeight = 84.dp

// Leveragers: a 48dp avatar and 12dp above and below.
private val LIGHT_ROW_MIN_HEIGHT = 72.dp

@Composable
internal fun RoomSummaryRow(
    room: RoomListRoomSummary,
    hideInviteAvatars: Boolean,
    isInviteSeen: Boolean,
    onClick: (RoomListRoomSummary) -> Unit,
    modifier: Modifier = Modifier,
    showUnreadCount: Boolean = false,
    showAllActivity: Boolean = false,
    eventSink: (RoomListEvent) -> Unit,
) {
    Box(modifier = modifier) {
        when (room.displayType) {
            RoomSummaryDisplayType.PLACEHOLDER -> {
                RoomSummaryPlaceholderRow()
            }
            RoomSummaryDisplayType.INVITE -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    hideAvatarImage = hideInviteAvatars,
                    onClick = onClick,
                    onLongClick = {
                        Timber.d("Long click on invite room")
                    },
                ) {
                    InviteNameAndIndicatorRow(name = room.name, isInviteSeen = isInviteSeen)
                    InviteSubtitle(isDm = room.isDm, inviteSender = room.inviteSender)
                    if (!room.isDm && room.inviteSender != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        InviteSenderView(
                            modifier = Modifier.fillMaxWidth(),
                            inviteSender = room.inviteSender,
                            hideAvatarImage = hideInviteAvatars
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    InviteButtonsRowMolecule(
                        onAcceptClick = {
                            eventSink(RoomListEvent.AcceptInvite(room))
                        },
                        onDeclineClick = {
                            eventSink(RoomListEvent.ShowDeclineInviteMenu(room))
                        }
                    )
                }
            }
            RoomSummaryDisplayType.ROOM -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    onClick = onClick,
                    onLongClick = {
                        eventSink(RoomListEvent.ShowContextMenu(room))
                    },
                ) {
                    NameAndTimestampRow(
                        name = room.name,
                        timestamp = room.timestamp,
                        isHighlighted = room.isHighlighted,
                        dmUserStatus = room.dmUserStatus,
                        hasNewContent = room.hasNewContent,
                    )
                    MessagePreviewAndIndicatorRow(room = room, showUnreadCount = showUnreadCount, showAllActivity = showAllActivity)
                }
            }
            RoomSummaryDisplayType.KNOCKED -> {
                RoomSummaryScaffoldRow(
                    room = room,
                    onClick = onClick,
                    onLongClick = {
                        Timber.d("Long click on knocked room")
                    },
                ) {
                    NameAndTimestampRow(
                        name = room.name,
                        timestamp = null,
                        isHighlighted = room.isHighlighted,
                        dmUserStatus = null,
                    )
                    if (room.canonicalAlias != null) {
                        Text(
                            text = room.canonicalAlias.value,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = ElementTheme.typography.fontBodyMdRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    Text(
                        text = stringResource(id = R.string.screen_roomlist_knock_event_sent_description),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.textSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomSummaryScaffoldRow(
    room: RoomListRoomSummary,
    onClick: (RoomListRoomSummary) -> Unit,
    onLongClick: (RoomListRoomSummary) -> Unit,
    modifier: Modifier = Modifier,
    hideAvatarImage: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val clickModifier = Modifier
        .combinedClickable(
            onClick = { onClick(room) },
            onLongClick = { onLongClick(room) },
            onLongClickLabel = stringResource(CommonStrings.action_open_context_menu),
            indication = ripple(),
            interactionSource = remember { MutableInteractionSource() }
        )
        .onKeyboardContextMenuAction { onLongClick(room) }
    // Leveragers: next to the conversation, the row is inset as a whole, and the one of its room is highlighted.
    val currentRoomId = LocalSidePanel.current?.currentRoomId
    val panelInset = if (currentRoomId != null) 8.dp else 0.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (currentRoomId != null) {
                    Modifier
                        .padding(horizontal = panelInset)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (currentRoomId == room.roomId.value) ElementTheme.colors.bgSubtleSecondary else Color.Transparent)
                } else {
                    Modifier
                }
            )
            // Leveragers: the lighter rows have a one-line preview.
            .heightIn(min = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) LIGHT_ROW_MIN_HEIGHT else minHeight)
            .then(clickModifier)
            .padding(horizontal = 16.dp - panelInset, vertical = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) 12.dp else 11.dp)
            .height(IntrinsicSize.Min),
    ) {
        Avatar(
            // Leveragers: smaller avatars in the lighter rows.
            avatarData = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) room.avatarData.copy(size = AvatarSize.LeveragersRoomListItem) else room.avatarData,
            avatarType = if (room.isSpace) {
                AvatarType.Space(isTombstoned = room.isTombstoned)
            } else {
                AvatarType.Room(
                    // Leveragers: smaller avatars in the lighter rows (direct messages are drawn from their heroes).
                    heroes = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) {
                        room.heroes.map { it.copy(size = AvatarSize.LeveragersRoomListItem) }.toImmutableList()
                    } else {
                        room.heroes
                    },
                    isTombstoned = room.isTombstoned,
                )
            },
            hideImage = hideAvatarImage,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content,
        )
    }
}

@Composable
private fun NameAndTimestampRow(
    name: String?,
    timestamp: String?,
    isHighlighted: Boolean,
    dmUserStatus: DisplayedStatus?,
    modifier: Modifier = Modifier,
    hasNewContent: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = spacedBy(16.dp)
    ) {
        val displayName = name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name)
        DisplayNameWithStatus(
            name = displayName,
            status = dmUserStatus,
            modifier = Modifier.weight(1f),
            // Leveragers: the name in bold only when there is something new.
            style = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS && hasNewContent) {
                ElementTheme.typography.fontBodyLgMedium.copy(fontWeight = FontWeight.SemiBold)
            } else {
                ElementTheme.typography.fontBodyLgMedium
            },
            nameColor = ElementTheme.colors.roomListRoomName,
            nameFontStyle = FontStyle.Italic.takeIf { name == null },
        )
        // Timestamp
        Text(
            text = timestamp.orEmpty(),
            // Leveragers: a smaller and paler time.
            style = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) ElementTheme.typography.fontBodyXsRegular else ElementTheme.typography.fontBodySmMedium,
            color = when {
                isHighlighted -> ElementTheme.colors.textActionAccent
                LeveragersConfig.HAS_LIGHT_ROOM_ROWS -> ElementTheme.colors.iconTertiary
                else -> ElementTheme.colors.roomListRoomMessageDate
            },
        )
    }
}

@Composable
private fun InviteSubtitle(
    isDm: Boolean,
    inviteSender: InviteSender?,
    modifier: Modifier = Modifier
) {
    val subtitle = if (isDm) {
        inviteSender?.userId?.value
    } else {
        null
    }
    if (subtitle != null) {
        Text(
            modifier = modifier.clipToBounds(),
            text = subtitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.roomListRoomMessage,
        )
    }
}

/** Leveragers: "Kimi: •••". */
@Composable
private fun AgentAtWork(name: String, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.leveragers_agent_at_work, name)
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier.weight(1f, fill = false),
            text = "$name:",
            color = ElementTheme.colors.roomListRoomMessage,
            style = ElementTheme.typography.fontBodyMdRegular,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TypingDots(size = 4.dp, color = ElementTheme.colors.textSecondary)
    }
}

@Composable
private fun MessagePreviewAndIndicatorRow(
    room: RoomListRoomSummary,
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
    modifier: Modifier = Modifier,
) {
    // Leveragers: not when the row comes on screen with an agent already at work.
    val agentVisibility = animateFloatAsState(
        targetValue = if (room.workingAgentName != null) 1f else 0f,
        animationSpec = if (room.workingAgentName != null) tween(SentenceTransition.ENTER_MILLIS, easing = SentenceTransition.enterEasing) else snap(),
        label = "agentAtWork",
    )
    Row(
        modifier = modifier.fillMaxWidth(),
    ) {
        if (room.isTombstoned) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.screen_roomlist_tombstoned_room_description),
                color = ElementTheme.colors.roomListRoomMessage,
                style = ElementTheme.typography.fontBodyMdRegular,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            if (room.latestEvent is LatestEvent.Error) {
                Icon(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(16.dp),
                    imageVector = CompoundIcons.ErrorSolid(),
                    // The last message contains the error.
                    contentDescription = null,
                    tint = ElementTheme.colors.iconCriticalPrimary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(CommonStrings.common_message_failed_to_send),
                    color = ElementTheme.colors.textCriticalPrimary,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (room.workingAgentName != null && room.latestEvent !is LatestEvent.Sending) {
                // Leveragers: the agent of the person is working, its dots take the place of the latest event.
                AgentAtWork(
                    name = room.workingAgentName,
                    modifier = Modifier
                        .weight(1f)
                        .sentenceVisibility(SentenceTransition.enterOffset) { agentVisibility.value },
                )
            } else {
                if (room.latestEvent is LatestEvent.Sending) {
                    Icon(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp),
                        imageVector = CompoundIcons.Time(),
                        contentDescription = stringResource(CommonStrings.common_sending),
                        tint = ElementTheme.colors.iconTertiary,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val messagePreview = room.latestEvent.content()
                val styledMessagePreview = messagePreview as? AnnotatedString ?: AnnotatedString(text = messagePreview?.toString().orEmpty())
                // Leveragers: a plain preview, without the sender's name in bold.
                val annotatedMessagePreview = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) AnnotatedString(styledMessagePreview.text) else styledMessagePreview
                // Leveragers: a one-line preview.
                val previewLines = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) 1 else 2
                Text(
                    modifier = Modifier
                        .weight(1f)
                        .clipToBounds(),
                    text = annotatedMessagePreview,
                    color = ElementTheme.colors.roomListRoomMessage,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    minLines = previewLines,
                    maxLines = previewLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        // Call and unread
        Row(
            modifier = Modifier
                // Used to force this line to be read aloud earlier than the latest event when using Talkback
                .zIndex(-1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = if (room.isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary
            if (room.hasRoomCall) {
                OnGoingCallIcon(
                    color = tint,
                    isAudio = room.activeCallIntent == CallIntent.AUDIO
                )
            }
            val isMuted = room.userDefinedNotificationMode == RoomNotificationMode.MUTE
            if (isMuted) {
                NotificationOffIndicatorAtom()
            } else if (room.numberOfUnreadMentions > 0) {
                MentionIndicatorAtom()
            }
            if (room.hasNewContent) {
                val contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages)
                UnreadIndicatorAtom(
                    color = tint,
                    count = room.unreadIndicatorCount(
                        showUnreadCount = showUnreadCount,
                        showAllActivity = showAllActivity,
                    ),
                    // Leveragers: Element's badge with the count for the rooms that notify, a quieter dot for the others.
                    dotIndicatorSize = if (LeveragersConfig.HAS_LIGHT_ROOM_ROWS) 9.dp else 12.dp,
                    contentDescription = contentDescription,
                )
            }
        }
    }
}

/**
 * Computes the value to pass to [UnreadIndicatorAtom] as `count`.
 * - `null`: nothing is displayed.
 * - `0`: dot indicator without a count.
 * - `> 0`: the number to display.
 */
internal fun RoomListRoomSummary.unreadIndicatorCount(
    showUnreadCount: Boolean,
    showAllActivity: Boolean,
): Long? {
    val isMuted = userDefinedNotificationMode == RoomNotificationMode.MUTE
    return when {
        // Show only unread notifications when the room is not muted and there are unread notifications
        !isMuted && numberOfUnreadNotifications > 0 -> if (showUnreadCount) numberOfUnreadNotifications else 0
        // If the room is manually marked as unread, show a dot regardless of the number of unread messages
        isMarkedUnread -> 0
        // Otherwise, show a dot for unread messages when showAllActivity is true and there are unread messages
        showAllActivity -> if (numberOfUnreadMessages > 0) 0 else null
        // Or don't display anything
        else -> null
    }
}

@Composable
private fun InviteNameAndIndicatorRow(
    name: String?,
    isInviteSeen: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            modifier = Modifier
                .weight(1f)
                .clipToBounds(),
            style = ElementTheme.typography.fontBodyLgMedium,
            text = name?.toSafeLength(ellipsize = true) ?: stringResource(id = CommonStrings.common_no_room_name),
            fontStyle = FontStyle.Italic.takeIf { name == null },
            color = ElementTheme.colors.roomListRoomName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!isInviteSeen) {
            UnreadIndicatorAtom(count = 0)
        }
    }
}

@Composable
private fun OnGoingCallIcon(
    color: Color,
    isAudio: Boolean
) {
    Icon(
        modifier = Modifier.size(16.dp),
        imageVector = if (isAudio) CompoundIcons.VoiceCallSolid() else CompoundIcons.VideoCallSolid(),
        contentDescription = stringResource(CommonStrings.a11y_notifications_ongoing_call),
        tint = color,
    )
}

@Composable
private fun NotificationOffIndicatorAtom() {
    Icon(
        modifier = Modifier.size(16.dp),
        contentDescription = stringResource(CommonStrings.a11y_notifications_muted),
        imageVector = CompoundIcons.NotificationsOffSolid(),
        tint = ElementTheme.colors.iconQuaternary,
    )
}

@Composable
private fun MentionIndicatorAtom() {
    Icon(
        modifier = Modifier.size(16.dp),
        contentDescription = stringResource(CommonStrings.a11y_notifications_new_mentions),
        imageVector = CompoundIcons.Mention(),
        tint = ElementTheme.colors.iconAccentPrimary,
    )
}

@PreviewsDayNight
@Composable
internal fun RoomSummaryRowPreview(@PreviewParameter(RoomListRoomSummaryPreviewParam::class) data: RoomListRoomSummary) = ElementPreview {
    RoomSummaryRow(
        room = data,
        hideInviteAvatars = false,
        // Set isInviteSeen to true for the preview when the room has name "Bob"
        isInviteSeen = data.name == "Bob",
        onClick = {},
        eventSink = {},
        showUnreadCount = data.numberOfUnreadNotifications > 0,
        showAllActivity = true,
    )
}

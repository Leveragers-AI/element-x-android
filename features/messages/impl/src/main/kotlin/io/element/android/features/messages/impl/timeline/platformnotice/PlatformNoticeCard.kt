/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.timeline.LocalTimelineEventRendererConfig
import io.element.android.features.messages.impl.timeline.model.event.LeveragersNoticeStyle
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.messages.rememberRoomMember
import io.element.android.wysiwyg.link.Link

private val cardShape = RoundedCornerShape(21.dp)
private val buttonShape = RoundedCornerShape(24.dp)

/** From this text size on, there is no room left beside the icon. */
internal const val STACKED_FONT_SCALE = 1.5f

/** Leveragers: a message of the platform, as a card in place of the bubble. */
@Composable
fun PlatformNoticeCard(
    content: PlatformNoticeContent,
    onLinkClick: (Link) -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val secret = content.notice.kind as? PlatformNotice.Kind.Secret
    if (secret != null) {
        PlatformNoticeSecretCard(content = content, secret = secret, onLongClick = onLongClick, modifier = modifier)
        return
    }
    val wording = rememberWording(content)
    val action = wording.action
    PlatformNoticeCardLayout(kind = content.notice.kind, wording = wording, isFullWidth = action != null, modifier = modifier) {
        if (action != null) {
            ActionButton(
                label = action.label,
                onClick = { onLinkClick(Link(url = action.url, text = action.label)) },
                onLongClick = onLongClick,
            )
        }
    }
}

/** The card and what its message is about, above its [actions]. */
@Composable
internal fun PlatformNoticeCardLayout(
    kind: PlatformNotice.Kind,
    wording: PlatformNoticeWording,
    isFullWidth: Boolean,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .widthIn(max = 450.dp)
            // Cards with a button share one width, so that several in a row line up.
            .then(if (isFullWidth) Modifier.fillMaxWidth() else Modifier)
            .background(LeveragersNoticeStyle.cardBackground(), cardShape)
            .border(1.dp, LeveragersNoticeStyle.cardBorder(), cardShape)
            .padding(start = 14.dp, end = 14.dp, top = 13.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Column(
            // The row of the message is read as a whole, with the name of its sender: the texts need to be a description to be part of it.
            modifier = Modifier.clearAndSetSemantics { contentDescription = wording.spokenText },
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            wording.context?.let { SecondaryText(it) }
            Subject(kind = kind, wording = wording)
        }
        actions()
    }
}

@Composable
internal fun rememberWording(content: PlatformNoticeContent): PlatformNoticeWording {
    val personId = content.notice.personId
    // The members may load after the messages, the name then shows up.
    val member = if (personId != null && MatrixPatterns.isUserId(personId)) rememberRoomMember(UserId(personId)) else null
    val reader = PlatformNoticeReader.from(personId, LocalTimelineEventRendererConfig.current.currentUserId, member)
    val nameStyle = SpanStyle(color = ElementTheme.colors.textPrimary, fontWeight = FontWeight.SemiBold)
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    return remember(content, reader, nameStyle, resources, configuration) {
        PlatformNoticeWording.create(content, reader, resources, nameStyle)
    }
}

@Composable
private fun Subject(kind: PlatformNotice.Kind, wording: PlatformNoticeWording) {
    val fontScale = LocalDensity.current.fontScale
    val icon = @Composable {
        PlatformNoticeIcon(kind = kind, size = (if (wording.action != null) 48.dp else 42.dp) * fontScale.coerceIn(1f, 1.5f))
    }
    val texts = @Composable {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = wording.title,
                style = ElementTheme.typography.fontBodyMdMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                color = ElementTheme.colors.textPrimary,
            )
            wording.account?.let { SecondaryText(AnnotatedString(it)) }
            wording.detail?.let { SecondaryText(AnnotatedString(it)) }
        }
    }
    if (fontScale >= STACKED_FONT_SCALE) {
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            icon()
            texts()
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
            icon()
            texts()
        }
    }
}

@Composable
internal fun SecondaryText(text: AnnotatedString, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = ElementTheme.colors.textPrimary.copy(alpha = 0.68f),
    )
}

@Composable
private fun PlatformNoticeIcon(kind: PlatformNotice.Kind, size: Dp) {
    val tint = PlatformNoticeStyle.tint(kind, isLight = ElementTheme.isLightTheme)
    Box(
        modifier = Modifier
            .size(size)
            .background(Brush.linearGradient(listOf(tint.start, tint.end)), RoundedCornerShape(size * 0.29f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(PlatformNoticeStyle.icon(kind)),
            contentDescription = null,
            tint = tint.icon,
            modifier = Modifier.size(size * 0.51f),
        )
    }
}

@Composable
internal fun ActionButton(
    label: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(buttonShape)
            .then(
                if (isPrimary) {
                    Modifier.background(ElementTheme.colors.bgActionPrimaryRest)
                } else {
                    Modifier.border(1.dp, ElementTheme.colors.borderInteractiveSecondary, buttonShape)
                }
            )
            // A long press opens the menu of the message, as on the rest of the card.
            .combinedClickable(role = Role.Button, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = ElementTheme.typography.fontBodyMdMedium,
            color = if (isPrimary) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
        )
    }
}

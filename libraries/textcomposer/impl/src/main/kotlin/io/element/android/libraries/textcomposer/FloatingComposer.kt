/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.textcomposer

import android.os.SystemClock
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.ui.media.contentvalidation.collectOverallState
import io.element.android.libraries.matrix.ui.media.contentvalidation.rememberEventContentValidationState
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetails
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToLineView
import io.element.android.libraries.matrix.ui.messages.reply.eventId
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.ui.strings.CommonStrings

/** Above that, a text takes several lines on any phone: no need to measure it. */
private const val SURELY_SEVERAL_LINES = 200

/** Wide enough for a shorter text to be on one line. */
private const val ONE_LINE_WIDTH = 32_000

private const val DOUBLE_TAP_MILLIS = 500L

/** Between the text above the buttons and the edges of the capsule. */
private val aboveButtonsMargin = 8.dp

/**
 * Leveragers: places the text field of the floating composer above the buttons that surround it, over the whole width, or leaves it
 * between them. It stays the same child of its row: in another one, it would lose the keyboard.
 *
 * @param text the text being written.
 * @param mode where the text is.
 * @param startButtonsWidth the width of what is before the field in its row.
 * @param endButtonsWidth the width of what is after.
 * @param buttonsHeight the height of the row of buttons.
 */
internal fun Modifier.aboveButtons(
    text: String,
    mode: TextPlacement,
    startButtonsWidth: Dp,
    endButtonsWidth: Dp,
    buttonsHeight: Dp,
): Modifier = layout { measurable, constraints ->
    val isAbove = when (mode) {
        TextPlacement.BetweenButtons -> false
        TextPlacement.AboveButtons -> true
        TextPlacement.AboveButtonsWhenSeveralLines ->
            text.length >= SURELY_SEVERAL_LINES ||
                text.contains('\n') ||
                // Always measured between the buttons, wherever the text is now. Otherwise a text that fits on one line only above the
                // buttons would keep moving up and down.
                text.isNotEmpty() && measurable.minIntrinsicHeight(constraints.maxWidth) > measurable.minIntrinsicHeight(ONE_LINE_WIDTH)
    }
    if (isAbove) {
        val extraStart = (startButtonsWidth - aboveButtonsMargin).roundToPx()
        val width = constraints.maxWidth + extraStart + (endButtonsWidth - aboveButtonsMargin).roundToPx()
        val height = buttonsHeight.roundToPx()
        val placeable = measurable.measure(constraints.offset(vertical = -height).copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, constraints.constrainHeight(placeable.height + height)) {
            placeable.placeRelative(-extraStart, 0)
        }
    } else {
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }
}

/**
 * Leveragers: ignores the second tap of a double tap, as the button under the finger is another one by then.
 *
 * @param buttons what the buttons are for. They take no tap just after it has changed.
 */
@Composable
internal fun rememberDoubleTapGuard(buttons: String): DoubleTapGuard {
    val guard = remember { DoubleTapGuard(buttons) }
    SideEffect { guard.onButtonsDisplayed(buttons) }
    return guard
}

internal class DoubleTapGuard(private var buttons: String) {
    private var changedAt: Long? = null

    fun onButtonsDisplayed(buttons: String) {
        if (buttons == this.buttons) return
        this.buttons = buttons
        changedAt = SystemClock.elapsedRealtime()
    }

    fun guard(onClick: () -> Unit): () -> Unit = {
        val changedAt = changedAt
        if (changedAt == null || SystemClock.elapsedRealtime() - changedAt > DOUBLE_TAP_MILLIS) onClick()
    }
}

internal enum class TextPlacement {
    BetweenButtons,
    AboveButtons,

    /** A short message keeps the compact capsule. */
    AboveButtonsWhenSeveralLines,
}

/** Leveragers: what is replied to or edited, on a single line above the text, in a thin outline. */
@Composable
internal fun FloatingComposerModeView(
    composerMode: MessageComposerMode.Special,
    onResetComposerMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(width = 1.dp, color = ElementTheme.colors.separatorPrimary, shape = CircleShape)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            when (composerMode) {
                is MessageComposerMode.Reply -> ReplyLine(composerMode.replyToDetails, composerMode.hideImage)
                is MessageComposerMode.Edit -> EditingLine(stringResource(CommonStrings.common_editing))
                is MessageComposerMode.EditCaption -> EditingLine(
                    stringResource(if (composerMode.content.isEmpty()) CommonStrings.common_adding_caption else CommonStrings.common_editing_caption)
                )
            }
        }
        // Easier to tap, without making the line higher.
        Box(modifier = Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .requiredSize(44.dp)
                    .clickable(
                        onClick = onResetComposerMode,
                        role = Role.Button,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 16.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    modifier = Modifier.size(16.dp),
                    imageVector = CompoundIcons.Close(),
                    contentDescription = stringResource(CommonStrings.action_close),
                    tint = ElementTheme.colors.iconSecondary,
                )
            }
        }
    }
}

@Composable
private fun ReplyLine(replyToDetails: InReplyToDetails, hideImage: Boolean) {
    val validationState = rememberEventContentValidationState(replyToDetails.eventId(), (replyToDetails as? InReplyToDetails.Ready)?.eventContent)
    val validationValue by validationState.collectOverallState()
    InReplyToLineView(
        inReplyTo = replyToDetails,
        hideImage = hideImage,
        contentValidationValue = validationValue,
    )
}

@Composable
private fun EditingLine(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            modifier = Modifier.size(16.dp),
            imageVector = CompoundIcons.EditSolid(),
            contentDescription = null,
            tint = ElementTheme.colors.iconSecondary,
        )
        Text(
            text = text,
            style = ElementTheme.typography.fontBodySmMedium,
            color = ElementTheme.colors.textSecondary,
            maxLines = 1,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun FloatingComposerModeViewPreview(
    @PreviewParameter(MessageComposerModeSpecialPreviewParam::class) mode: MessageComposerMode.Special
) = ElementPreview {
    FloatingComposerModeView(
        composerMode = mode,
        onResetComposerMode = {},
        modifier = Modifier.padding(8.dp),
    )
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.InfiniteTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.TimelineRoomInfo
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.EventRowLayoutId
import io.element.android.features.messages.impl.timeline.components.MessageEventBubble
import io.element.android.features.messages.impl.timeline.components.TimelineItemEventRowContentLayout
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.bubble.BubbleState
import io.element.android.features.messages.impl.typing.DOTS_PERIOD_MILLIS
import io.element.android.features.messages.impl.typing.dotPeaks
import io.element.android.features.messages.impl.typing.lift
import io.element.android.features.messages.impl.typing.rememberAnimationsEnabled
import io.element.android.libraries.designsystem.colors.AvatarColorsProvider
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import io.element.android.libraries.matrix.ui.messages.sender.SenderName
import io.element.android.libraries.matrix.ui.messages.sender.SenderNameMode
import kotlinx.collections.immutable.persistentMapOf
import kotlin.math.max

/** One pass of the light over the sentence, as on Element Web. */
private const val LIGHT_PERIOD_MILLIS = 2600
private const val ENTER_MILLIS = 280
private const val LEAVE_MILLIS = 200
private val sentenceSlide = 9.dp

private const val NBSP = '\u00A0'

/**
 * Leveragers: the bubble stands where the next message of the agent will come. It is laid out by the row and the bubble of the
 * messages; what this file repeats, the margins of `TimelineItemEventRow` and its sender, is checked by AgentBubbleViewTest.
 */
@Composable
internal fun AgentBubbleView(
    state: AgentBubbleState,
    timelineRoomInfo: TimelineRoomInfo,
    modifier: Modifier = Modifier,
) {
    val bubbleState = BubbleState(
        groupPosition = if (state.joinsLastMessage) TimelineItemGroupPosition.Last else TimelineItemGroupPosition.None,
        isMine = false,
        timelineRoomInfo = timelineRoomInfo,
    )
    val description = state.line
        ?: pluralStringResource(R.plurals.screen_room_typing_notification, 1, state.agentProfile.getDisplayName() ?: state.agentId.value)
    Column(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }) {
        Spacer(modifier = Modifier.height(if (state.joinsLastMessage) 2.dp else 16.dp))
        TimelineItemEventRowContentLayout(
            modifier = Modifier.fillMaxWidth(),
            isMine = false,
            cutTopStart = bubbleState.cutTopStart,
            isDm = timelineRoomInfo.isDm,
        ) {
            if (bubbleState.cutTopStart) {
                AgentSender(
                    state = state,
                    modifier = Modifier
                        .layoutId(EventRowLayoutId.Sender)
                        .padding(horizontal = 16.dp)
                        .zIndex(1f),
                )
            }
            MessageEventBubble(
                modifier = Modifier
                    .layoutId(EventRowLayoutId.Message)
                    .keepTallest(),
                state = bubbleState,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {},
                onLongClick = {},
                isMessage = false,
            ) {
                AgentSentences(line = state.line)
            }
        }
    }
}

@Composable
private fun AgentSender(state: AgentBubbleState, modifier: Modifier = Modifier) {
    Row(modifier = modifier.clearAndSetSemantics { }) {
        Avatar(avatarData = state.agentAvatar, avatarType = AvatarType.User)
        SenderName(
            modifier = Modifier.padding(horizontal = 4.dp),
            senderId = state.agentId,
            senderProfile = state.agentProfile,
            senderNameMode = SenderNameMode.Timeline(AvatarColorsProvider.provide(state.agentAvatar.id).foreground),
        )
    }
}

/** The room of the tallest sentence stays: the messages above don't move from one to the next. */
@Composable
private fun Modifier.keepTallest(): Modifier {
    val tallest = remember { intArrayOf(0) }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        tallest[0] = max(tallest[0], placeable.height)
        layout(placeable.width, tallest[0]) { placeable.place(0, 0) }
    }
}

/** A sentence takes its final width at once and only the bubble around it moves: no word changes line on the way. */
@Composable
private fun AgentSentences(line: String?) {
    val slide = with(LocalDensity.current) { sentenceSlide.roundToPx() }
    val transition = if (rememberAnimationsEnabled()) rememberInfiniteTransition(label = "agentAtWork") else null
    // Shared by the sentences: the wave goes on from one to the next.
    val dots = transition?.animatePhase(DOTS_PERIOD_MILLIS)
    val light = transition?.animatePhase(LIGHT_PERIOD_MILLIS)
    AnimatedContent(
        targetState = line,
        modifier = Modifier.clearAndSetSemantics { },
        transitionSpec = {
            val enter = fadeIn(tween(ENTER_MILLIS)) + slideInVertically(tween(ENTER_MILLIS)) { slide }
            val exit = fadeOut(tween(LEAVE_MILLIS)) + slideOutVertically(tween(LEAVE_MILLIS)) { -slide }
            enter togetherWith exit using SizeTransform(clip = false) { _, _ -> tween(ENTER_MILLIS) }
        },
        contentAlignment = Alignment.TopStart,
        label = "agentSentence",
    ) { text ->
        AgentSentence(line = text, dots = dots, light = light)
    }
}

@Composable
private fun InfiniteTransition.animatePhase(periodMillis: Int): () -> Float {
    val phase = animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMillis, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    // Read while drawing only: the sentence isn't composed again at each frame.
    return remember(phase) { { phase.value } }
}

/**
 * The dots end the sentence, on its line: they are drawn in a room of the text that never leaves the last word. They keep moving when the
 * sentence doesn't, so that a step that lasts never looks frozen.
 *
 * @param line `null` for the dots alone.
 * @param dots how far the dots are in their wave, `null` when the animations are turned off.
 * @param light how far the light is over the sentence, `null` when the animations are turned off.
 */
@Composable
private fun AgentSentence(line: String?, dots: (() -> Float)?, light: (() -> Float)?) {
    val layout = remember { mutableStateOf<TextLayoutResult?>(null) }
    val textColor = ElementTheme.colors.textSecondary
    val lightColor = ElementTheme.colors.textPrimary
    val text = remember(line) {
        buildAnnotatedString {
            if (line != null) append(line + NBSP)
            appendInlineContent(DOTS_ID, "\u2026")
        }
    }
    val dotsMargin = if (line == null) 0f else DOTS_MARGIN
    Text(
        text = text,
        modifier = Modifier
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .drawWithContent {
                drawContent()
                layout.value?.let { drawDots(it, dots?.invoke(), lightColor, isAlone = line == null) }
            }
            // Only what the sentence covers takes the light.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                light?.invoke()?.let { drawLight(it, textColor, lightColor) }
            },
        style = ElementTheme.typography.fontBodyLgRegular,
        color = textColor,
        // Empty: the light would take the dots with the text.
        inlineContent = persistentMapOf(
            DOTS_ID to InlineTextContent(
                Placeholder(width = (dotsMargin + DOTS_WIDTH).sp, height = DOT_SIZE.sp, placeholderVerticalAlign = PlaceholderVerticalAlign.AboveBaseline)
            ) {}
        ),
        onTextLayout = { layout.value = it },
    )
}

private fun DrawScope.drawLight(phase: Float, textColor: Color, lightColor: Color) {
    val center = size.width * (-0.4f + 1.8f * phase)
    val reach = size.width * 0.3f
    drawRect(
        brush = Brush.horizontalGradient(listOf(textColor, lightColor, textColor), startX = center - reach, endX = center + reach),
        blendMode = BlendMode.SrcIn,
    )
}

// In sp, to grow with the text: dots 4 wide, 3 apart, as on Element Web.
private const val DOT_SIZE = 4f
private const val DOT_STEP = 7f
private const val DOTS_WIDTH = DOT_SIZE + 2 * DOT_STEP

/** With the space before them, 8 between the last word and the dots. */
private const val DOTS_MARGIN = 4f
private const val DOTS_ID = "dots"

private fun DrawScope.drawDots(layout: TextLayoutResult, phase: Float?, color: Color, isAlone: Boolean) {
    val box = layout.placeholderRects.firstOrNull() ?: return
    val radius = DOT_SIZE.sp.toPx() / 2
    // The dots alone are in the middle of their line.
    val restingY = if (isAlone) size.height / 2 else box.bottom - radius
    dotPeaks.forEachIndexed { index, peak ->
        val lift = phase?.let { lift(it, peak) }
        drawCircle(
            color = color,
            radius = radius,
            center = Offset(
                x = box.right - radius - ((dotPeaks.lastIndex - index) * DOT_STEP).sp.toPx(),
                y = restingY - (2.5f * (lift ?: 0f)).sp.toPx(),
            ),
            alpha = if (lift == null) 0.5f else 0.35f + 0.45f * lift,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun AgentBubbleViewPreview(@PreviewParameter(AgentBubbleStatePreviewParam::class) state: AgentBubbleState) = ElementPreview {
    AgentBubbleView(state = state, timelineRoomInfo = aTimelineRoomInfo())
}

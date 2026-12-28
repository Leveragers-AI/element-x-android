/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.TimelineRoomInfo
import io.element.android.features.messages.impl.timeline.aTimelineRoomInfo
import io.element.android.features.messages.impl.timeline.components.EventRowLayoutId
import io.element.android.features.messages.impl.timeline.components.TimelineItemEventRowContentLayout
import io.element.android.features.messages.impl.timeline.model.TimelineItemGroupPosition
import io.element.android.features.messages.impl.timeline.model.bubble.BubbleState
import io.element.android.libraries.designsystem.colors.AvatarColorsProvider
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.leveragers.SentenceTransition
import io.element.android.libraries.designsystem.leveragers.TypingDots
import io.element.android.libraries.designsystem.leveragers.rememberAnimationsEnabled
import io.element.android.libraries.designsystem.leveragers.sentenceVisibility
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName
import io.element.android.libraries.matrix.ui.messages.sender.SenderName
import io.element.android.libraries.matrix.ui.messages.sender.SenderNameMode
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import kotlin.math.max

private const val LIGHT_PERIOD_MILLIS = 2800
private const val LIGHT_CROSSING_MILLIS = 2016
private const val LIGHT_DELAY_MILLIS = 600
private val lightEasing = CubicBezierEasing(0.4f, 0.1f, 0.6f, 0.9f)
private val lightHalfWidth = 88.dp

/** How lit the sentence is, by distance to the middle of the light, in dp. */
private val lightProfile = listOf(-88 to 0f, -66 to 0.12f, -40 to 0.5f, -16 to 0.88f, 0 to 1f, 16 to 0.88f, 40 to 0.5f, 66 to 0.12f, 88 to 0f)

/** Where the light starts and ends, before and after the sentence. */
private val lightMargin = 120.dp

/**
 * Leveragers: a line of text without a bubble, that nobody takes for an answer. It stands where the next message of the agent will
 * come, laid out by the row of the messages; what this file repeats, the margins of `TimelineItemEventRow` and of its text, and its
 * sender, is checked by AgentStepViewTest.
 */
@Composable
internal fun AgentStepView(
    state: AgentStepState,
    timelineRoomInfo: TimelineRoomInfo,
    modifier: Modifier = Modifier,
) {
    // Where the avatar and the name are, as for a message.
    val cutTopStart = BubbleState(
        groupPosition = if (state.joinsLastMessage) TimelineItemGroupPosition.Last else TimelineItemGroupPosition.None,
        isMine = false,
        timelineRoomInfo = timelineRoomInfo,
    ).cutTopStart
    val description = state.line
        ?: pluralStringResource(R.plurals.screen_room_typing_notification, 1, state.agentProfile.getDisplayName() ?: state.agentId.value)
    Column(modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }) {
        Spacer(modifier = Modifier.height(if (state.joinsLastMessage) 2.dp else 16.dp))
        TimelineItemEventRowContentLayout(
            modifier = Modifier.fillMaxWidth(),
            isMine = false,
            cutTopStart = cutTopStart,
            isDm = timelineRoomInfo.isDm,
        ) {
            if (cutTopStart) {
                AgentSender(
                    state = state,
                    modifier = Modifier
                        .layoutId(EventRowLayoutId.Sender)
                        .padding(horizontal = 16.dp)
                        .zIndex(1f),
                )
            }
            AgentStepLine(
                state = state,
                modifier = Modifier
                    .layoutId(EventRowLayoutId.Message)
                    .padding(end = 72.dp),
            )
        }
    }
}

/** The dots never stop, they say that the agent works; the sentence beside them says on what. */
@Composable
private fun AgentStepLine(state: AgentStepState, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .testTag(TestTags.agentStep)
            .clearAndSetSemantics { }
            .keepTallest()
            // Where the text of a message starts in its bubble.
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // On the first line of the sentence.
        Box(modifier = Modifier.alignByBaseline(), contentAlignment = Alignment.Center) {
            Text(text = " ", style = ElementTheme.typography.fontBodyLgRegular)
            TypingDots()
        }
        if (state.line != null) {
            AgentSentences(
                line = state.line,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .alignByBaseline(),
            )
            // After a minute: a step that lasts never looks frozen.
            if (state.workingMinutes >= 1) {
                Text(
                    modifier = Modifier.alignByBaseline(),
                    text = stringResource(R.string.leveragers_agent_working_minutes, state.workingMinutes),
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = sentenceColor(lit = 0f),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun AgentSender(state: AgentStepState, modifier: Modifier = Modifier) {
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

/** One at a time: the next sentence comes once the last one is gone. */
@Composable
private fun AgentSentences(line: String, modifier: Modifier = Modifier) {
    AnimatedContent(
        targetState = line,
        modifier = modifier,
        transitionSpec = {
            EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished using
                SizeTransform(clip = false) { _, _ -> snap(SentenceTransition.LEAVE_MILLIS) }
        },
        contentAlignment = Alignment.TopStart,
        label = "agentSentence",
    ) { text ->
        val visibility = transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.PostExit) {
                    tween(SentenceTransition.LEAVE_MILLIS, easing = EaseIn)
                } else {
                    tween(SentenceTransition.ENTER_MILLIS, delayMillis = SentenceTransition.LEAVE_MILLIS, easing = SentenceTransition.enterEasing)
                }
            },
            label = "agentSentenceVisibility",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val isLeaving = transition.targetState == EnterExitState.PostExit
        AgentSentence(
            text = text,
            modifier = Modifier.sentenceVisibility(if (isLeaving) SentenceTransition.leaveOffset else SentenceTransition.enterOffset) { visibility.value },
        )
    }
}

/** A wide, soft light, of the same width whatever the sentence, crosses it, then rests before it comes back. */
@Composable
private fun AgentSentence(text: String, modifier: Modifier = Modifier) {
    val light = if (rememberAnimationsEnabled()) {
        rememberInfiniteTransition(label = "agentSentenceLight").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = keyframes {
                    durationMillis = LIGHT_PERIOD_MILLIS
                    0f at 0 using lightEasing
                    1f at LIGHT_CROSSING_MILLIS
                },
                initialStartOffset = StartOffset(LIGHT_DELAY_MILLIS),
            ),
            label = "agentSentenceLightProgress",
        )
    } else {
        null
    }
    val lightColors = lightProfile.map { (distance, lit) -> (distance + 88) / 176f to sentenceColor(lit) }.toTypedArray()
    Text(
        text = text,
        modifier = modifier
            // Only what the sentence covers takes the light.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // Read while drawing only: the sentence isn't composed again at each frame.
                light?.value?.let { progress ->
                    val center = -lightMargin.toPx() + (size.width + 2 * lightMargin.toPx()) * progress
                    drawRect(
                        brush = Brush.horizontalGradient(
                            *lightColors,
                            startX = center - lightHalfWidth.toPx(),
                            endX = center + lightHalfWidth.toPx(),
                        ),
                        blendMode = BlendMode.SrcIn,
                    )
                }
            },
        style = ElementTheme.typography.fontBodyLgRegular,
        color = sentenceColor(lit = if (light == null) 0f else 1f),
    )
}

/** From 0, the colour at rest, to 1, in the middle of the light. */
@Composable
@ReadOnlyComposable
private fun sentenceColor(lit: Float): Color = ElementTheme.colors.textPrimary.let { it.copy(alpha = it.alpha * (0.66f + 0.34f * lit)) }

@PreviewsDayNight
@Composable
internal fun AgentStepViewPreview(@PreviewParameter(AgentStepStatePreviewParam::class) state: AgentStepState) = ElementPreview {
    AgentStepView(state = state, timelineRoomInfo = aTimelineRoomInfo())
}

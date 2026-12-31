/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.verifysession.impl.outgoing

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.appconfig.ApplicationConfig
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.verifysession.impl.R
import io.element.android.features.verifysession.impl.emoji.toEmojiResource
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationState.Step
import io.element.android.features.verifysession.impl.ui.VerificationContentVerifying
import io.element.android.features.verifysession.impl.ui.aDecimalsSessionVerificationData
import io.element.android.features.verifysession.impl.ui.aEmojisSessionVerificationData
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityColors
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityHeader
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityIconStyle
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityPage
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityTitle
import io.element.android.libraries.designsystem.leveragers.LeveragersPrimaryButton
import io.element.android.libraries.designsystem.leveragers.LeveragersSecondaryButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.leveragersDisplayTextStyle
import io.element.android.libraries.matrix.api.verification.SessionVerificationData
import io.element.android.libraries.matrix.api.verification.VerificationEmoji
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.libraries.designsystem.R as DesignSystemR

/**
 * Leveragers: the confirmation of this device by another one, as on Element Web and in the iOS app: the request is
 * sent at once, then the person accepts it on the other device (step 1) and compares the symbols (step 2).
 */
@Composable
fun LeveragersOutgoingVerificationView(
    state: OutgoingVerificationState,
    onFinish: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val step = state.step
    fun withdrawRequest() {
        // Back to the choice: the request on the other device is withdrawn.
        state.eventSink(OutgoingVerificationViewEvent.Cancel)
        onBack()
    }
    fun goBack() {
        when (step) {
            Step.Completed -> onFinish()
            is Step.Verifying -> if (step.state.isLoading()) withdrawRequest() else state.eventSink(OutgoingVerificationViewEvent.DeclineVerification)
            Step.Initial, Step.AwaitingOtherDeviceResponse, Step.Ready -> withdrawRequest()
            Step.Canceled -> onBack()
            Step.Loading, Step.Exit -> Unit
        }
    }
    BackHandler { goBack() }

    LeveragersIdentityPage(
        modifier = modifier,
        onBackClick = if (step is Step.Completed) null else ::goBack,
    ) {
        when {
            step is Step.Loading || step is Step.Exit -> CircularProgressIndicator()
            state.isResendingRequest -> Waiting()
            step is Step.Verifying && state.isOtherDeviceLate -> OtherDeviceLate(step = step, eventSink = state.eventSink)
            step is Step.Verifying -> Challenge(step = step, eventSink = state.eventSink)
            step is Step.Canceled -> Retry(
                title = stringResource(R.string.screen_session_verification_leveragers_cancelled_title),
                subtitle = stringResource(R.string.screen_session_verification_leveragers_cancelled_subtitle),
                onResend = { state.eventSink(OutgoingVerificationViewEvent.ResendRequest) },
            )
            step is Step.Completed -> {
                // The same as the confirmed screen after the recovery key.
                LeveragersIdentityHeader(
                    icon = CompoundIcons.Check(),
                    iconStyle = LeveragersIdentityIconStyle.Success,
                    title = stringResource(DesignSystemR.string.screen_identity_confirmed_leveragers_title),
                    subtitle = stringResource(DesignSystemR.string.screen_identity_confirmed_leveragers_subtitle),
                )
                LeveragersPrimaryButton(
                    text = stringResource(CommonStrings.action_continue),
                    onClick = onFinish,
                    modifier = Modifier.padding(top = 28.dp),
                )
            }
            state.isRequestUnanswered -> Retry(
                title = stringResource(R.string.screen_session_verification_leveragers_silent_title),
                subtitle = stringResource(R.string.screen_session_verification_leveragers_silent_subtitle),
                onResend = { state.eventSink(OutgoingVerificationViewEvent.ResendRequest) },
            )
            else -> Waiting()
        }
    }
}

@Composable
private fun ColumnScope.Waiting() {
    LeveragersVerificationDevicesArt(modifier = Modifier.clearAndSetSemantics {})
    StepLabel(number = 1)
    LeveragersIdentityTitle(
        title = stringResource(R.string.screen_session_verification_leveragers_waiting_title),
        subtitle = stringResource(R.string.screen_session_verification_leveragers_waiting_subtitle),
        modifier = Modifier.padding(top = 6.dp),
    )
    Row(
        modifier = Modifier
            .padding(top = 20.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PulsingDot()
        Text(
            text = stringResource(R.string.screen_session_verification_leveragers_waiting_status),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun ColumnScope.Challenge(step: Step.Verifying, eventSink: (OutgoingVerificationViewEvent) -> Unit) {
    val isWaiting = step.state.isLoading()
    StepLabel(number = 2)
    LeveragersIdentityTitle(
        title = stringResource(R.string.screen_session_verification_leveragers_compare_title),
        subtitle = stringResource(R.string.screen_session_verification_leveragers_compare_subtitle),
        modifier = Modifier.padding(top = 6.dp),
    )
    Symbols(step.data)
    Column(
        modifier = Modifier.padding(top = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LeveragersPrimaryButton(
            text = stringResource(
                if (isWaiting) R.string.screen_session_verification_leveragers_waiting_status else R.string.screen_session_verification_leveragers_match
            ),
            onClick = { eventSink(OutgoingVerificationViewEvent.ConfirmVerification) },
            enabled = !isWaiting,
            showProgress = isWaiting,
        )
        LeveragersSecondaryButton(
            text = stringResource(R.string.screen_session_verification_leveragers_no_match),
            onClick = { eventSink(OutgoingVerificationViewEvent.DeclineVerification) },
            enabled = !isWaiting,
        )
    }
}

/** Confirmed here, but not on the other device: the symbols stay, to be compared there. */
@Composable
private fun ColumnScope.OtherDeviceLate(step: Step.Verifying, eventSink: (OutgoingVerificationViewEvent) -> Unit) {
    StepLabel(number = 2)
    LeveragersIdentityTitle(
        title = stringResource(R.string.screen_session_verification_leveragers_late_title),
        subtitle = stringResource(R.string.screen_session_verification_leveragers_late_subtitle),
        modifier = Modifier.padding(top = 6.dp),
    )
    Symbols(step.data)
    ResendButton(onResend = { eventSink(OutgoingVerificationViewEvent.ResendRequest) })
}

@Composable
private fun Symbols(data: SessionVerificationData) {
    when (data) {
        is SessionVerificationData.Emojis -> EmojiGrid(
            data = data,
            modifier = Modifier.padding(top = 24.dp),
        )
        is SessionVerificationData.Decimals -> VerificationContentVerifying(
            data = data,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

@Composable
private fun ColumnScope.Retry(title: String, subtitle: String, onResend: () -> Unit) {
    LeveragersIdentityHeader(
        icon = CompoundIcons.Devices(),
        title = title,
        subtitle = subtitle,
    )
    ResendButton(onResend = onResend)
}

@Composable
private fun ResendButton(onResend: () -> Unit) {
    LeveragersPrimaryButton(
        text = stringResource(R.string.screen_session_verification_leveragers_resend),
        onClick = onResend,
        modifier = Modifier.padding(top = 28.dp),
    )
}

@Composable
private fun StepLabel(number: Int) {
    Text(
        text = stringResource(R.string.screen_session_verification_leveragers_step, number),
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 24.dp),
    )
}

/** The symbols to compare on small cards, 4 a row, 2 with the largest font sizes so that their names stay whole. */
@Composable
private fun EmojiGrid(data: SessionVerificationData.Emojis, modifier: Modifier = Modifier) {
    val columns = if (LocalDensity.current.fontScale >= 1.5f) 2 else 4
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // By position: the same symbol can come twice.
        data.emojis.chunked(columns).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { emoji -> EmojiTile(emoji = emoji, modifier = Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun EmojiTile(emoji: VerificationEmoji, modifier: Modifier = Modifier) {
    val emojiResource = emoji.number.toEmojiResource()
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .background(ElementTheme.colors.bgSubtleSecondary, shape)
            .border(1.dp, ElementTheme.colors.borderInteractiveSecondary, shape)
            .padding(top = 10.dp, bottom = 8.dp, start = 2.dp, end = 2.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(
            painter = painterResource(emojiResource.drawableRes),
            contentDescription = null,
            modifier = Modifier.size(32.dp),
        )
        Text(
            text = stringResource(emojiResource.nameRes).replaceFirstChar { it.uppercase() },
            style = ElementTheme.typography.fontBodyXsRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            // One line, so every tile has the same height.
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A green dot with a halo that grows and fades, saying that the screen is waiting. Still in previews. */
@Composable
private fun PulsingDot() {
    val green = Color(0xFF059669)
    val progress = if (LocalInspectionMode.current) {
        0.5f
    } else {
        val transition = rememberInfiniteTransition(label = "leveragersPulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1600, easing = LinearOutSlowInEasing), RepeatMode.Restart),
            label = "leveragersPulseProgress",
        )
        value
    }
    Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .scale(0.6f + 0.8f * progress)
                .background(green.copy(alpha = 0.35f * (1f - progress)), CircleShape)
        )
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(green, CircleShape)
        )
    }
}

/** A computer and a phone, each receiving the request: shows the person where to look. Thin lines, as on the web. */
@Composable
private fun LeveragersVerificationDevicesArt(modifier: Modifier = Modifier) {
    val line = ElementTheme.colors.borderInteractiveHovered
    val surface = LeveragersIdentityColors.surface
    Box(
        modifier = modifier
            .width(302.dp)
            .height(164.dp),
    ) {
        // The computer: a screen with the app and a notification, then its base.
        Column(
            modifier = Modifier.align(Alignment.BottomStart),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val screenShape = RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp)
            Box(
                modifier = Modifier
                    .size(width = 236.dp, height = 142.dp)
                    .background(surface, screenShape)
                    .border(1.5.dp, line, screenShape)
                    .padding(5.dp),
            ) {
                ComputerApp()
                Notification(
                    isSmall = false,
                    modifier = Modifier
                        .padding(start = 57.dp, top = 9.dp)
                        .width(128.dp),
                )
            }
            val baseShape = RoundedCornerShape(bottomStart = 9.dp, bottomEnd = 9.dp)
            Box(
                modifier = Modifier
                    .size(width = 272.dp, height = 7.dp)
                    .background(ElementTheme.colors.bgSubtleSecondary, baseShape)
                    .border(1.5.dp, line, baseShape)
            )
        }
        // The phone, in front of the computer's corner, with the time and the notification.
        val phoneShape = RoundedCornerShape(17.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-2).dp)
                .background(ElementTheme.colors.bgCanvasDefault, RoundedCornerShape(22.dp))
                .padding(5.dp)
                .size(width = 90.dp, height = 146.dp)
                .background(surface, phoneShape)
                .border(1.5.dp, line, phoneShape)
                .padding(5.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 22.dp, height = 5.dp)
                        .background(line, CircleShape)
                )
                Text(
                    text = "9:41",
                    style = leveragersDisplayTextStyle(fontSize = 17.sp, fontWeight = FontWeight.Normal),
                    color = ElementTheme.colors.textSecondary,
                )
                Notification(isSmall = true)
            }
        }
    }
}

/** The app on the computer's screen: a sidebar and a few messages, in faint lines. */
@Composable
private fun ComputerApp() {
    val faint = ElementTheme.colors.borderInteractiveSecondary
    Row(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(5.dp))
            .background(ElementTheme.colors.bgSubtleSecondary),
    ) {
        Column(
            modifier = Modifier
                .width(68.dp)
                .fillMaxHeight()
                .background(LeveragersIdentityColors.surface)
                .padding(vertical = 8.dp, horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(0.8f, 0.6f, 0.7f, 0.45f).forEach { fraction ->
                Bar(width = 60.dp * fraction, color = faint)
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
        ) {
            Bar(width = 90.dp, color = faint)
            Bar(width = 68.dp, color = ElementTheme.colors.bgDecorative4, modifier = Modifier.align(Alignment.End))
            Bar(width = 120.dp, color = faint)
        }
    }
}

@Composable
private fun Bar(width: Dp, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = width, height = 4.dp)
            .background(color, CircleShape)
    )
}

/** The notification drawn on the other device, with its two buttons. */
@Composable
private fun Notification(isSmall: Boolean, modifier: Modifier = Modifier) {
    val surface = LeveragersIdentityColors.surface
    val shape = RoundedCornerShape(if (isSmall) 8.dp else 9.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(elevation = 6.dp, shape = shape, ambientColor = Color.Black.copy(alpha = 0.12f), spotColor = Color.Black.copy(alpha = 0.12f))
            .background(surface, shape)
            .padding(if (isSmall) 5.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Image(
                painter = painterResource(DesignSystemR.drawable.leveragers_logo),
                contentDescription = null,
                modifier = Modifier
                    .size(if (isSmall) 9.dp else 11.dp)
                    .clip(RoundedCornerShape(2.dp)),
            )
            TinyText(
                text = ApplicationConfig.PRODUCTION_APPLICATION_NAME,
                fontSize = if (isSmall) 6.sp else 7.sp,
                color = ElementTheme.colors.textSecondary,
            )
        }
        TinyText(
            text = stringResource(R.string.screen_session_verification_leveragers_notification_title),
            fontSize = if (isSmall) 6.5.sp else 8.sp,
            color = ElementTheme.colors.textPrimary,
            maxLines = 3,
        )
        Row(
            modifier = Modifier.padding(top = if (isSmall) 2.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isSmall) 3.dp else 4.dp),
        ) {
            Pill(
                text = stringResource(R.string.screen_session_verification_leveragers_notification_decline),
                isSmall = isSmall,
                isAccept = false,
                modifier = Modifier.weight(1f),
            )
            Pill(
                text = stringResource(R.string.screen_session_verification_leveragers_notification_accept),
                isSmall = isSmall,
                isAccept = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Pill(text: String, isSmall: Boolean, isAccept: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(
                if (isAccept) ElementTheme.colors.bgActionPrimaryRest else ElementTheme.colors.bgSubtlePrimary,
                RoundedCornerShape(if (isSmall) 4.dp else 5.dp),
            )
            .padding(vertical = if (isSmall) 2.dp else 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        TinyText(
            text = text,
            fontSize = if (isSmall) 6.sp else 7.sp,
            color = if (isAccept) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textSecondary,
        )
    }
}

/** Text of the drawing: it keeps its size whatever the font size chosen in the system settings, like a picture. */
@Composable
private fun TinyText(text: String, fontSize: TextUnit, color: Color, maxLines: Int = 1) {
    val fontScale = LocalDensity.current.fontScale
    Text(
        text = text,
        style = ElementTheme.typography.fontBodyXsMedium.copy(fontSize = fontSize / fontScale, lineHeight = fontSize * 1.25f / fontScale),
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@PreviewsDayNight
@Composable
internal fun LeveragersOutgoingVerificationViewPreview(
    @PreviewParameter(LeveragersOutgoingVerificationStatePreviewParam::class) state: OutgoingVerificationState
) = ElementPreview {
    LeveragersOutgoingVerificationView(
        state = state,
        onFinish = {},
        onBack = {},
    )
}

internal class LeveragersOutgoingVerificationStatePreviewParam : PreviewParameterProvider<OutgoingVerificationState> {
    override val values: Sequence<OutgoingVerificationState>
        get() = sequenceOf(
            aLeveragersOutgoingVerificationState(step = Step.AwaitingOtherDeviceResponse),
            aLeveragersOutgoingVerificationState(step = Step.AwaitingOtherDeviceResponse, isRequestUnanswered = true),
            aLeveragersOutgoingVerificationState(step = Step.Verifying(aEmojisSessionVerificationData(), AsyncData.Uninitialized)),
            aLeveragersOutgoingVerificationState(step = Step.Verifying(aEmojisSessionVerificationData(), AsyncData.Loading())),
            aLeveragersOutgoingVerificationState(step = Step.Verifying(aDecimalsSessionVerificationData(), AsyncData.Uninitialized)),
            aLeveragersOutgoingVerificationState(step = Step.Canceled),
            aLeveragersOutgoingVerificationState(step = Step.Completed),
            aLeveragersOutgoingVerificationState(step = Step.Loading),
            aLeveragersOutgoingVerificationState(step = Step.Verifying(aEmojisSessionVerificationData(), AsyncData.Loading()), isOtherDeviceLate = true),
        )
}

internal fun aLeveragersOutgoingVerificationState(
    step: Step,
    isRequestUnanswered: Boolean = false,
    isOtherDeviceLate: Boolean = false,
    isResendingRequest: Boolean = false,
    eventSink: (OutgoingVerificationViewEvent) -> Unit = {},
) = OutgoingVerificationState(
    step = step,
    request = anOutgoingSessionVerificationRequest(),
    isBranded = true,
    isRequestUnanswered = isRequestUnanswered,
    isOtherDeviceLate = isOtherDeviceLate,
    isResendingRequest = isResendingRequest,
    eventSink = eventSink,
)

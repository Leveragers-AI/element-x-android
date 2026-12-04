/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.login.impl.screens.onboarding

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.appconfig.ApplicationConfig
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.login.impl.R
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.leveragersDisplayTextStyle
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.designsystem.R as DesignSystemR

// The logo's cyan, for the halo behind it.
private val LogoGlow = Color(0xFF2EF5E2)

/**
 * Leveragers: the sign-in screen as in the iOS app, the brand lockup of the home screen centred above an email field,
 * in place of Element's start screen (LeveragersConfig.HAS_BRANDED_SIGN_IN).
 *
 * Seven taps on the version report a problem, as before; a long press on it opens the developer options, in debug
 * builds only, instead of Element's icon.
 */
@Composable
internal fun LeveragersSignInView(
    state: OnBoardingState,
    emailSignIn: EmailSignInState,
    isSigningIn: Boolean,
    onDeveloperSettingsClick: () -> Unit,
    onReportProblem: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault)
            .imePadding(),
    ) {
        val minHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.weight(1f).heightIn(min = 48.dp))
            BrandLockup()
            Spacer(modifier = Modifier.weight(1f).heightIn(min = 48.dp))
            SignInForm(
                state = state,
                emailSignIn = emailSignIn,
                isSigningIn = isSigningIn,
                modifier = Modifier.widthIn(max = 480.dp),
            )
            Version(
                state = state,
                onDeveloperSettingsClick = onDeveloperSettingsClick,
                onReportProblem = onReportProblem,
                modifier = Modifier.padding(top = 28.dp, bottom = 8.dp),
            )
        }
    }
}

/** The logo on a faint halo of its own cyan, the app's name below it; it fades in, unless animations are off. */
@Composable
private fun BrandLockup() {
    val context = LocalContext.current
    val isInPreview = LocalInspectionMode.current
    val appearance = remember {
        val animationsOff = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        Animatable(if (isInPreview || animationsOff) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        appearance.animateTo(1f, tween(durationMillis = 600))
    }
    Column(
        modifier = Modifier.graphicsLayer {
            alpha = appearance.value
            translationY = (1f - appearance.value) * 10.dp.toPx()
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .background(Brush.radialGradient(listOf(LogoGlow.copy(alpha = 0.22f), Color.Transparent)), CircleShape)
            )
            Image(
                painter = painterResource(DesignSystemR.drawable.leveragers_logo),
                contentDescription = null,
                modifier = Modifier
                    .shadow(elevation = 22.dp, shape = RoundedCornerShape(24.dp), spotColor = ElementTheme.colors.textPrimary)
                    .size(92.dp)
                    .clip(RoundedCornerShape(24.dp)),
            )
        }
        Text(
            text = ApplicationConfig.PRODUCTION_APPLICATION_NAME,
            style = leveragersDisplayTextStyle(fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
            color = ElementTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.leveragers_sign_in_brand_tagline),
            style = leveragersDisplayTextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal),
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SignInForm(
    state: OnBoardingState,
    emailSignIn: EmailSignInState,
    isSigningIn: Boolean,
    modifier: Modifier = Modifier,
) {
    val isBusy = emailSignIn.isLookingUp || isSigningIn
    val focusManager = LocalFocusManager.current
    val submit = {
        focusManager.clearFocus()
        state.eventSink(OnBoardingEvent.SubmitEmail)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.leveragers_sign_in_message),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        EmailField(
            email = emailSignIn.email,
            hasError = emailSignIn.error != null,
            enabled = !isBusy,
            onEmailChange = { state.eventSink(OnBoardingEvent.SetEmail(it)) },
            onSubmit = submit,
        )
        val errorText = when (emailSignIn.error) {
            EmailSignInError.InvalidEmail -> stringResource(R.string.leveragers_sign_in_invalid_email)
            EmailSignInError.FrontDoorUnreachable -> stringResource(R.string.leveragers_sign_in_front_door_error)
            null -> null
        }
        if (errorText != null) {
            Text(
                text = errorText,
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textCriticalPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
            )
        }
        ContinueButton(
            canContinue = emailSignIn.email.isNotBlank() || isBusy,
            isBusy = isBusy,
            onClick = submit,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** A white field with a fine border and an envelope, its hint inside it; navy when active, red on an error. */
@Composable
private fun EmailField(
    email: String,
    hasError: Boolean,
    enabled: Boolean,
    onEmailChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val borderColor = when {
        hasError -> ElementTheme.colors.borderCriticalPrimary
        isFocused -> ElementTheme.colors.textPrimary
        else -> ElementTheme.colors.borderInteractiveSecondary
    }
    val label = stringResource(R.string.leveragers_sign_in_email_label)
    BasicTextField(
        value = email,
        onValueChange = { value -> onEmailChange(value.filterNot { it == '\n' || it == '\r' }) },
        enabled = enabled,
        singleLine = true,
        textStyle = ElementTheme.typography.fontBodyLgRegular.copy(color = ElementTheme.colors.textPrimary),
        cursorBrush = SolidColor(ElementTheme.colors.textPrimary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .semantics { contentDescription = label }
            .testTag(TestTags.loginEmailUsername),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // At least 56 dp, taller with the font size chosen in the system settings.
                    .heightIn(min = 56.dp)
                    .background(if (ElementTheme.isLightTheme) Color.White else ElementTheme.colors.bgSubtleSecondary, shape)
                    .border(width = if (isFocused || hasError) 1.5.dp else 1.dp, color = borderColor, shape = shape)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = CompoundIcons.Email(),
                    contentDescription = null,
                    tint = if (isFocused) ElementTheme.colors.iconPrimary else ElementTheme.colors.iconTertiary,
                    modifier = Modifier.size(20.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (email.isEmpty()) {
                        Text(
                            text = stringResource(R.string.leveragers_sign_in_email_placeholder),
                            style = ElementTheme.typography.fontBodyLgRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                    }
                    innerTextField()
                }
            }
        },
    )
}

/** "Continue" in a navy capsule, a faint outline of it until an address is typed; it shrinks a little when pressed. */
@Composable
private fun ContinueButton(
    canContinue: Boolean,
    isBusy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (isPressed) 0.98f else 1f, label = "continueScale")
    Box(
        modifier = modifier
            .fillMaxWidth()
            // At least 56 dp, taller with the font size chosen in the system settings.
            .heightIn(min = 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (canContinue) ElementTheme.colors.bgActionPrimaryRest else ElementTheme.colors.textPrimary.copy(alpha = 0.06f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = canContinue && !isBusy,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .testTag(TestTags.loginContinue),
        contentAlignment = Alignment.Center,
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = ElementTheme.colors.textOnSolidPrimary,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                text = stringResource(R.string.leveragers_sign_in_continue),
                style = ElementTheme.typography.fontBodyLgMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (canContinue) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary.copy(alpha = 0.35f),
            )
        }
    }
}

@Composable
private fun Version(
    state: OnBoardingState,
    onDeveloperSettingsClick: () -> Unit,
    onReportProblem: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(id = R.string.screen_onboarding_app_version, state.version),
        style = ElementTheme.typography.fontBodyXsRegular,
        color = ElementTheme.colors.iconTertiary,
        modifier = modifier
            .combinedClickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = {
                    if (state.canReportBug) onReportProblem() else state.eventSink(OnBoardingEvent.OnVersionClick)
                },
                onLongClick = onDeveloperSettingsClick.takeIf { state.showDeveloperSettings },
            )
            .padding(8.dp),
    )
}

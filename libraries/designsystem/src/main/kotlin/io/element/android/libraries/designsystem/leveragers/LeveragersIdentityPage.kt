/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.leveragers

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.appconfig.ApplicationConfig
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.R
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.leveragersDisplayTextStyle

/**
 * Leveragers: the layout of the identity confirmation screens, as on Element Web and in the iOS app: the brand on top,
 * one centred column, a footer at the bottom.
 */
@Composable
fun LeveragersIdentityPage(
    modifier: Modifier = Modifier,
    onBackClick: (() -> Unit)? = null,
    footer: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(top = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (onBackClick != null) {
                    BackButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(end = 8.dp),
                    )
                }
                LeveragersBrandLockup()
            }
            Spacer(modifier = Modifier.weight(1f).heightIn(min = 40.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 440.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
            Spacer(modifier = Modifier.weight(1f).heightIn(min = 40.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = footer,
            )
        }
    }
}

/** The logo, the app's name and "by Leveragers", small, as at the top of the web's identity screens. */
@Composable
private fun LeveragersBrandLockup() {
    val appName = ApplicationConfig.PRODUCTION_APPLICATION_NAME
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            painter = painterResource(R.drawable.leveragers_logo),
            contentDescription = null,
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(7.dp)),
        )
        Column {
            Text(
                text = appName,
                style = leveragersDisplayTextStyle(fontSize = 15.sp),
                color = ElementTheme.colors.textPrimary,
            )
            Text(
                text = stringResource(R.string.leveragers_brand_tagline),
                style = leveragersDisplayTextStyle(fontSize = 11.sp, fontWeight = FontWeight.Normal),
                color = ElementTheme.colors.textSecondary,
            )
        }
    }
}

/** How the icon above the title of an identity confirmation screen looks. */
enum class LeveragersIdentityIconStyle {
    /** A rounded square in a subtle colour. */
    Neutral,

    /** A green circle, once the device is confirmed. */
    Success,
}

/** The icon, title and subtitle at the top of an identity confirmation screen. */
@Composable
fun LeveragersIdentityHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    iconStyle: LeveragersIdentityIconStyle = LeveragersIdentityIconStyle.Neutral,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LeveragersIdentityIcon(icon = icon, style = iconStyle)
        LeveragersIdentityTitle(
            title = title,
            subtitle = subtitle,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}

/** The title and subtitle of an identity confirmation screen, centred. */
@Composable
fun LeveragersIdentityTitle(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = leveragersDisplayTextStyle(fontSize = 22.sp, letterSpacing = (-0.2).sp),
            color = ElementTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = subtitle,
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun LeveragersIdentityIcon(icon: ImageVector, style: LeveragersIdentityIconStyle) {
    when (style) {
        LeveragersIdentityIconStyle.Neutral -> Box(
            modifier = Modifier
                .size(56.dp)
                .background(ElementTheme.colors.bgSubtlePrimary, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ElementTheme.colors.iconPrimary,
                modifier = Modifier.size(26.dp),
            )
        }
        LeveragersIdentityIconStyle.Success -> Box(
            modifier = Modifier
                .size(64.dp)
                .background(LeveragersIdentityColors.successBackground, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = LeveragersIdentityColors.successIcon,
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

/** Colours of the identity confirmation screens that Compound doesn't have in the Leveragers palette. */
object LeveragersIdentityColors {
    /** The web's emerald: the Leveragers palette turns Compound's success colours navy. */
    val successIcon: Color
        @Composable get() = if (ElementTheme.isLightTheme) Color(0xFF059669) else Color(0xFF34D399)

    val successBackground: Color
        @Composable get() = if (ElementTheme.isLightTheme) Color(0xFFECFDF5) else Color(0x33059669)

    /** White on the cream canvas, Element's raised surface in dark theme. */
    val surface: Color
        @Composable get() = if (ElementTheme.isLightTheme) Color.White else ElementTheme.colors.bgSubtleSecondary
}

/** The filled navy capsule of the Leveragers screens, as on the sign-in screen; it shrinks a little when pressed. */
@Composable
fun LeveragersPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showProgress: Boolean = false,
) {
    LeveragersCapsuleButton(
        text = text,
        onClick = onClick,
        isPrimary = true,
        enabled = enabled,
        showProgress = showProgress,
        modifier = modifier,
    )
}

/** The outlined capsule of the Leveragers screens, for the second choice under a filled one. */
@Composable
fun LeveragersSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    LeveragersCapsuleButton(
        text = text,
        onClick = onClick,
        isPrimary = false,
        enabled = enabled,
        showProgress = false,
        modifier = modifier,
    )
}

@Composable
private fun LeveragersCapsuleButton(
    text: String,
    onClick: () -> Unit,
    isPrimary: Boolean,
    enabled: Boolean,
    showProgress: Boolean,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(targetValue = if (isPressed && isPrimary) 0.98f else 1f, label = "leveragersButtonScale")
    val contentColor = if (isPrimary) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary
    Box(
        modifier = modifier
            .fillMaxWidth()
            // At least 56 dp, taller with the font size chosen in the system settings.
            .heightIn(min = 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.55f
            }
            .clip(CircleShape)
            .then(
                if (isPrimary) {
                    Modifier.background(ElementTheme.colors.bgActionPrimaryRest)
                } else {
                    Modifier
                        .background(if (isPressed) ElementTheme.colors.bgSubtlePrimary else Color.Transparent)
                        .border(1.dp, ElementTheme.colors.borderInteractiveSecondary, CircleShape)
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled && !showProgress,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (showProgress) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
            }
            Text(
                text = text,
                style = ElementTheme.typography.fontBodyLgMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** A small grey text button, for "Sign out" at the bottom of a screen. */
@Composable
fun LeveragersQuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
        textAlign = TextAlign.Center,
        modifier = modifier
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

/**
 * The confirmed screen, as on Element Web: the brand on top, a green check, and the button below.
 */
@Composable
fun LeveragersIdentityConfirmedView(
    onContinueClick: () -> Unit,
    continueText: String,
    modifier: Modifier = Modifier,
) {
    LeveragersIdentityPage(modifier = modifier) {
        LeveragersIdentityHeader(
            icon = CompoundIcons.Check(),
            iconStyle = LeveragersIdentityIconStyle.Success,
            title = stringResource(R.string.screen_identity_confirmed_leveragers_title),
            subtitle = stringResource(R.string.screen_identity_confirmed_leveragers_subtitle),
        )
        LeveragersPrimaryButton(
            text = continueText,
            onClick = onContinueClick,
            modifier = Modifier.padding(top = 28.dp),
        )
    }
}

@PreviewsDayNight
@Composable
internal fun LeveragersIdentityConfirmedViewPreview() = ElementPreview {
    LeveragersIdentityConfirmedView(
        onContinueClick = {},
        continueText = "Continue",
    )
}

@PreviewsDayNight
@Composable
internal fun LeveragersIdentityButtonsPreview() = ElementPreview {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LeveragersPrimaryButton(text = "Yes, they match", onClick = {})
        LeveragersPrimaryButton(text = "Waiting…", onClick = {}, showProgress = true, enabled = false)
        LeveragersSecondaryButton(text = "No, they're different", onClick = {})
        LeveragersQuietButton(text = "Sign out", onClick = {})
    }
}

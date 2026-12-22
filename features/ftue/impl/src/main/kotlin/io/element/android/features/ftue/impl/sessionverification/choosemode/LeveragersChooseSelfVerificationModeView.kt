/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.ftue.impl.sessionverification.choosemode

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.ftue.impl.R
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityColors
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityHeader
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityPage
import io.element.android.libraries.designsystem.leveragers.LeveragersPrimaryButton
import io.element.android.libraries.designsystem.leveragers.LeveragersQuietButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text

/**
 * Leveragers: the identity confirmation of a new device, as on Element Web and in the iOS app: another device first, the
 * recovery key second, and no reset of the identity. Without either, or when the recovery key was accepted without
 * confirming this device ([hasRecoveryKeyFailed]), the Leveragers team helps confirm the device.
 */
@Composable
fun LeveragersChooseSelfVerificationModeView(
    state: ChooseSelfVerificationModeState,
    hasRecoveryKeyFailed: Boolean,
    onUseAnotherDevice: () -> Unit,
    onUseRecoveryKey: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activity = LocalActivity.current
    BackHandler {
        activity?.finish()
    }
    LeveragersIdentityPage(
        modifier = modifier,
        footer = {
            LeveragersQuietButton(
                text = stringResource(R.string.screen_identity_confirmation_sign_out),
                onClick = onSignOut,
            )
        },
    ) {
        when (val buttonsState = state.buttonsState) {
            is AsyncData.Success -> Choice(
                hasDevice = buttonsState.data.canUseAnotherDevice,
                hasKey = buttonsState.data.canUseRecoveryKey,
                hasRecoveryKeyFailed = hasRecoveryKeyFailed,
                onUseAnotherDevice = onUseAnotherDevice,
                onUseRecoveryKey = onUseRecoveryKey,
            )
            AsyncData.Uninitialized,
            is AsyncData.Loading,
            is AsyncData.Failure -> CircularProgressIndicator()
        }
    }
}

@Composable
private fun ColumnScope.Choice(
    hasDevice: Boolean,
    hasKey: Boolean,
    hasRecoveryKeyFailed: Boolean,
    onUseAnotherDevice: () -> Unit,
    onUseRecoveryKey: () -> Unit,
) {
    LeveragersIdentityHeader(
        icon = CompoundIcons.Shield(),
        title = stringResource(R.string.screen_identity_confirmation_leveragers_title),
        subtitle = stringResource(
            if (hasDevice) R.string.screen_identity_confirmation_leveragers_subtitle else R.string.screen_identity_confirmation_leveragers_subtitle_alone
        ),
    )
    if (hasRecoveryKeyFailed) {
        Text(
            text = stringResource(R.string.screen_identity_confirmation_leveragers_key_failed),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textCriticalPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
    DeviceOption(
        hasDevice = hasDevice,
        onClick = onUseAnotherDevice,
        modifier = Modifier.padding(top = 28.dp),
    )
    // The message above already says to contact the Leveragers team.
    if (!hasDevice && !hasRecoveryKeyFailed) {
        Text(
            text = stringResource(
                if (hasKey) R.string.screen_identity_confirmation_leveragers_alone_tip else R.string.screen_identity_confirmation_leveragers_contact
            ),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
    if (hasKey) {
        val text = stringResource(R.string.screen_identity_confirmation_leveragers_use_recovery_key)
        if (hasDevice) {
            // A link under the card: the other device comes first.
            Text(
                text = text,
                style = ElementTheme.typography.fontBodyMdMedium.copy(textDecoration = TextDecoration.Underline),
                color = ElementTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onUseRecoveryKey)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 13.dp),
            )
        } else {
            LeveragersPrimaryButton(
                text = text,
                onClick = onUseRecoveryKey,
                modifier = Modifier.padding(top = 28.dp),
            )
        }
    }
}

/** The card offering the other device, greyed out when no other device is signed in. */
@Composable
private fun DeviceOption(
    hasDevice: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(LeveragersIdentityColors.surface)
            .border(
                width = if (hasDevice) 1.5.dp else 1.dp,
                color = if (hasDevice) ElementTheme.colors.textPrimary else ElementTheme.colors.borderInteractiveSecondary,
                shape = shape,
            )
            .clickable(enabled = hasDevice, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(ElementTheme.colors.bgSubtlePrimary, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = CompoundIcons.Devices(),
                contentDescription = null,
                tint = if (hasDevice) ElementTheme.colors.iconPrimary else ElementTheme.colors.iconTertiary,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.screen_identity_confirmation_leveragers_device_title),
                style = ElementTheme.typography.fontBodyMdMedium,
                color = ElementTheme.colors.textPrimary,
            )
            Text(
                text = stringResource(
                    if (hasDevice) {
                        R.string.screen_identity_confirmation_leveragers_device_description
                    } else {
                        R.string.screen_identity_confirmation_leveragers_device_none
                    }
                ),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
        if (hasDevice) {
            Icon(
                imageVector = CompoundIcons.ChevronRight(),
                contentDescription = null,
                tint = ElementTheme.colors.iconTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun LeveragersChooseSelfVerificationModeViewPreview(
    @PreviewParameter(ChooseSelfVerificationModeStatePreviewParam::class) state: ChooseSelfVerificationModeState
) = ElementPreview {
    LeveragersChooseSelfVerificationModeView(
        state = state,
        hasRecoveryKeyFailed = false,
        onUseAnotherDevice = {},
        onUseRecoveryKey = {},
        onSignOut = {},
    )
}

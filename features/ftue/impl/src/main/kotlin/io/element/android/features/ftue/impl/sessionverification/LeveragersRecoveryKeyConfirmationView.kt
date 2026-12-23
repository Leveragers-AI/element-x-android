/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.ftue.impl.sessionverification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityConfirmedView
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityPage
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/** Leveragers: how long the device can take to become verified, as after a verification with another device (RustSessionVerificationService). */
internal val DEVICE_VERIFIED_DELAY = 20.seconds

/**
 * Leveragers: the end of the confirmation with the recovery key. A key can be accepted without confirming this device, when
 * what it opens on the homeserver is out of date or has no signing keys: the confirmed screen only comes once the device is
 * verified, and [onNotConfirmed] is called when it still isn't after a while.
 */
@Composable
internal fun LeveragersRecoveryKeyConfirmationView(
    isDeviceVerified: Boolean,
    onContinueClick: () -> Unit,
    onNotConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isDeviceVerified) {
        LeveragersIdentityConfirmedView(
            onContinueClick = onContinueClick,
            continueText = stringResource(CommonStrings.action_continue),
            modifier = modifier,
        )
    } else {
        val latestOnNotConfirmed by rememberUpdatedState(onNotConfirmed)
        LaunchedEffect(Unit) {
            delay(DEVICE_VERIFIED_DELAY)
            latestOnNotConfirmed()
        }
        LeveragersIdentityPage(modifier = modifier) {
            CircularProgressIndicator()
        }
    }
}

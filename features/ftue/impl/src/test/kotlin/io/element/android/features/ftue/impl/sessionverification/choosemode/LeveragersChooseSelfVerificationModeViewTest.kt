/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.ftue.impl.sessionverification.choosemode

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.ftue.impl.R
import io.element.android.libraries.architecture.AsyncData
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * Leveragers: the identity confirmation of a new device, as on Element Web.
 */
class LeveragersChooseSelfVerificationModeViewTest : RobolectricTest() {
    @Config(qualifiers = "h1024dp")
    @Test
    fun `clicking on the other device calls the callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setView(
                aChooseSelfVerificationModeState(AsyncData.Success(aButtonsState(canUseAnotherDevice = true))),
                onUseAnotherDevice = callback,
            )
            clickOn(R.string.screen_identity_confirmation_leveragers_device_title)
        }
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `clicking on the recovery key link under the other device calls the callback`() = runAndroidComposeUiTest {
        clickOnUseRecoveryKey(canUseAnotherDevice = true)
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `clicking on the recovery key button without another device calls the callback`() = runAndroidComposeUiTest {
        clickOnUseRecoveryKey(canUseAnotherDevice = false)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.clickOnUseRecoveryKey(canUseAnotherDevice: Boolean) {
        ensureCalledOnce { callback ->
            setView(
                aChooseSelfVerificationModeState(AsyncData.Success(aButtonsState(canUseAnotherDevice = canUseAnotherDevice, canUseRecoveryKey = true))),
                onUseRecoveryKey = callback,
            )
            clickOn(R.string.screen_identity_confirmation_leveragers_use_recovery_key)
        }
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `without another device, the card is disabled and the recovery key is offered`() = runAndroidComposeUiTest {
        setView(aChooseSelfVerificationModeState(AsyncData.Success(aButtonsState(canUseAnotherDevice = false, canUseRecoveryKey = true))))
        val context = activity!!
        // The card holds its texts and is disabled.
        onNodeWithText(context.getString(R.string.screen_identity_confirmation_leveragers_device_none)).assertIsNotEnabled()
        onNodeWithText(context.getString(R.string.screen_identity_confirmation_leveragers_alone_tip)).assertExists()
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `without another device nor recovery key, the Leveragers team is the way, without identity reset`() = runAndroidComposeUiTest {
        setView(aChooseSelfVerificationModeState(AsyncData.Success(aButtonsState(canUseAnotherDevice = false, canUseRecoveryKey = false))))
        val context = activity!!
        onNodeWithText(context.getString(R.string.screen_identity_confirmation_leveragers_contact)).assertExists()
        onNodeWithText(context.getString(R.string.screen_identity_confirmation_leveragers_use_recovery_key)).assertDoesNotExist()
        onNodeWithText(context.getString(R.string.screen_identity_confirmation_cannot_confirm)).assertDoesNotExist()
    }

    @Config(qualifiers = "h1024dp")
    @Test
    fun `when the recovery key didn't confirm the device, the Leveragers team is the way`() = runAndroidComposeUiTest {
        setView(
            aChooseSelfVerificationModeState(AsyncData.Success(aButtonsState(canUseAnotherDevice = false, canUseRecoveryKey = true))),
            hasRecoveryKeyFailed = true,
        )
        val context = activity!!
        onNodeWithText(context.getString(R.string.screen_identity_confirmation_leveragers_key_failed)).assertExists()
        // No longer invited to use the recovery key.
        onNodeWithText(context.getString(R.string.screen_identity_confirmation_leveragers_alone_tip)).assertDoesNotExist()
    }

    @Test
    fun `clicking on sign out calls the callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setView(aChooseSelfVerificationModeState(), onSignOut = callback)
            clickOn(R.string.screen_identity_confirmation_sign_out)
        }
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setView(
        state: ChooseSelfVerificationModeState,
        hasRecoveryKeyFailed: Boolean = false,
        onUseAnotherDevice: () -> Unit = EnsureNeverCalled(),
        onUseRecoveryKey: () -> Unit = EnsureNeverCalled(),
        onSignOut: () -> Unit = EnsureNeverCalled(),
    ) {
        setContent {
            LeveragersChooseSelfVerificationModeView(
                state = state,
                hasRecoveryKeyFailed = hasRecoveryKeyFailed,
                onUseAnotherDevice = onUseAnotherDevice,
                onUseRecoveryKey = onUseRecoveryKey,
                onSignOut = onSignOut,
            )
        }
    }
}

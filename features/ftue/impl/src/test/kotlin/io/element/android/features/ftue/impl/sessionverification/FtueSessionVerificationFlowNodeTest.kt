/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.ftue.impl.sessionverification

import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.navmodel.backstack.activeElement
import com.google.common.truth.Truth.assertThat
import io.element.android.features.ftue.impl.sessionverification.FtueSessionVerificationFlowNode.NavTarget
import io.element.android.features.logout.api.direct.aDirectLogoutState
import io.element.android.features.securebackup.api.SecureBackupEntryPoint
import io.element.android.features.verifysession.api.OutgoingVerificationEntryPoint
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureCalledOnce
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.assertNoNodeWithText
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.lambda.lambdaError
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.annotation.Config
import io.element.android.libraries.designsystem.R as DesignSystemR

/**
 * Leveragers: the end of the confirmation with the recovery key, which the SDK can accept without this device being verified.
 */
class FtueSessionVerificationFlowNodeTest : RobolectricTest() {
    private val sessionVerificationService = FakeSessionVerificationService(initialSessionVerifiedStatus = SessionVerifiedStatus.NotVerified)

    @Config(qualifiers = "h1024dp")
    @Test
    fun `the confirmed screen waits for this device to be verified`() = runAndroidComposeUiTest {
        val onContinue = EnsureCalledOnce()
        setConfirmedContent(createFlowNode(onContinue = onContinue))
        mainClock.advanceTimeBy(5_000)
        assertNoNodeWithText(DesignSystemR.string.screen_identity_confirmed_leveragers_title)

        sessionVerificationService.emitVerifiedStatus(SessionVerifiedStatus.Verified)
        mainClock.advanceTimeBy(1_000)
        onNodeWithText(activity!!.getString(DesignSystemR.string.screen_identity_confirmed_leveragers_title)).assertExists()
        clickOn(CommonStrings.action_continue)
        onContinue.assertSuccess()
    }

    @Test
    fun `when this device doesn't become verified, back to the choice, until it does`() = runAndroidComposeUiTest {
        val flowNode = createFlowNode()
        setConfirmedContent(flowNode)
        mainClock.advanceTimeBy(DEVICE_VERIFIED_DELAY.inWholeMilliseconds + 1_000)
        assertNoNodeWithText(DesignSystemR.string.screen_identity_confirmed_leveragers_title)
        assertThat(flowNode.backstack.activeElement).isEqualTo(NavTarget.Root(hasRecoveryKeyFailed = true))

        // On a slow network, the device becomes verified later.
        sessionVerificationService.emitVerifiedStatus(SessionVerifiedStatus.Verified)
        waitForIdle()
        assertThat(flowNode.backstack.activeElement).isEqualTo(NavTarget.Confirmed)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setConfirmedContent(flowNode: FtueSessionVerificationFlowNode) {
        val confirmedNode = flowNode.resolve(NavTarget.Confirmed, BuildContext.root(null))
        setContent {
            confirmedNode.View(Modifier)
        }
    }

    private fun createFlowNode(onContinue: () -> Unit = EnsureNeverCalled()) = FtueSessionVerificationFlowNode(
        buildContext = BuildContext.root(null),
        plugins = listOf(
            object : FtueSessionVerificationFlowNode.Callback {
                override fun onDone() = onContinue()
            }
        ),
        outgoingVerificationEntryPoint = object : OutgoingVerificationEntryPoint {
            override fun createNode(
                parentNode: Node,
                buildContext: BuildContext,
                params: OutgoingVerificationEntryPoint.Params,
                callback: OutgoingVerificationEntryPoint.Callback,
            ) = lambdaError()
        },
        secureBackupEntryPoint = object : SecureBackupEntryPoint {
            override fun createNode(
                parentNode: Node,
                buildContext: BuildContext,
                params: SecureBackupEntryPoint.Params,
                callback: SecureBackupEntryPoint.Callback,
            ) = lambdaError()
        },
        directLogoutPresenter = { aDirectLogoutState() },
        directLogoutView = {},
        sessionVerificationService = sessionVerificationService,
    )
}

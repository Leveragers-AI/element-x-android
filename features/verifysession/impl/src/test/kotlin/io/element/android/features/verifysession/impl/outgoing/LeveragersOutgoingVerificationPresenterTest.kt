/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.verifysession.impl.outgoing

import com.google.common.truth.Truth.assertThat
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationState.Step
import io.element.android.libraries.matrix.api.verification.SessionVerificationData
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.matrix.api.verification.VerificationFlowState
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/**
 * Leveragers: the confirmation of this device by another one, as on Element Web and in the iOS app.
 */
@ExperimentalCoroutinesApi
class LeveragersOutgoingVerificationPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    @Test
    fun `present - the request goes to the other device at once, and the symbols come once it accepts`() = runTest {
        val requestDeviceVerificationRecorder = lambdaRecorder<Unit> {}
        val startSasVerificationRecorder = lambdaRecorder<Unit> {}
        val service = unverifiedSessionService(
            requestDeviceVerificationLambda = requestDeviceVerificationRecorder,
            startSasVerificationLambda = startSasVerificationRecorder,
        )
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            val waiting = consumeItemsUntilPredicate { it.step == Step.AwaitingOtherDeviceResponse }.last()
            assertThat(waiting.isBranded).isTrue()
            // The fake service answers after 1 ms.
            advanceTimeBy(1.seconds)
            requestDeviceVerificationRecorder.assertions().isCalledOnce()

            // No "Start" to tap once the other device accepts.
            service.emitVerificationFlowState(VerificationFlowState.DidAcceptVerificationRequest)
            consumeItemsUntilPredicate { it.step == Step.Ready }
            advanceTimeBy(1.seconds)
            startSasVerificationRecorder.assertions().isCalledOnce()

            service.emitVerificationFlowState(VerificationFlowState.DidStartSasVerification)
            service.emitVerificationFlowState(VerificationFlowState.DidReceiveVerificationData(SessionVerificationData.Emojis(emptyList())))
            consumeItemsUntilPredicate { it.step is Step.Verifying }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the screen says so when the other device leaves the request unanswered`() = runTest {
        val service = unverifiedSessionService()
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            val waiting = consumeItemsUntilPredicate { it.step == Step.AwaitingOtherDeviceResponse }.last()
            assertThat(waiting.isRequestUnanswered).isFalse()

            advanceTimeBy(UNANSWERED_REQUEST_DELAY + 1.seconds)
            val unanswered = consumeItemsUntilPredicate { it.isRequestUnanswered }.last()
            assertThat(unanswered.step).isEqualTo(Step.AwaitingOtherDeviceResponse)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - sending the request again cancels the unanswered one first, then sends a new one`() = runTest {
        val requestDeviceVerificationRecorder = lambdaRecorder<Unit> {}
        val cancelVerificationRecorder = lambdaRecorder<Unit> {}
        val service = unverifiedSessionService(
            requestDeviceVerificationLambda = requestDeviceVerificationRecorder,
            cancelVerificationLambda = cancelVerificationRecorder,
        )
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            consumeItemsUntilPredicate { it.step == Step.AwaitingOtherDeviceResponse }
            advanceTimeBy(UNANSWERED_REQUEST_DELAY + 1.seconds)
            val unanswered = consumeItemsUntilPredicate { it.isRequestUnanswered }.last()

            unanswered.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            consumeItemsUntilPredicate { it.isResendingRequest }
            val resent = consumeItemsUntilPredicate { it.step == Step.AwaitingOtherDeviceResponse && !it.isResendingRequest }.last()
            assertThat(resent.isRequestUnanswered).isFalse()
            advanceTimeBy(1.seconds)

            cancelVerificationRecorder.assertions().isCalledOnce()
            requestDeviceVerificationRecorder.assertions().isCalledExactly(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - after a cancellation, sending the request again sends a new one`() = runTest {
        val requestDeviceVerificationRecorder = lambdaRecorder<Unit> {}
        val service = unverifiedSessionService(requestDeviceVerificationLambda = requestDeviceVerificationRecorder)
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            consumeItemsUntilPredicate { it.step == Step.AwaitingOtherDeviceResponse }
            advanceTimeBy(1.seconds)
            service.emitVerificationFlowState(VerificationFlowState.DidCancel)
            val cancelled = consumeItemsUntilPredicate { it.step == Step.Canceled }.last()

            cancelled.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            consumeItemsUntilPredicate { it.step == Step.AwaitingOtherDeviceResponse && !it.isResendingRequest }
            advanceTimeBy(1.seconds)

            requestDeviceVerificationRecorder.assertions().isCalledExactly(2)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the verification of another person keeps Element's flow`() = runTest {
        val service = unverifiedSessionService()
        createOutgoingVerificationPresenter(
            service = service,
            verificationRequest = anOutgoingUserVerificationRequest(),
            isBranded = true,
        ).test {
            val state = awaitItem()
            assertThat(state.step).isEqualTo(Step.Initial)
            assertThat(state.isBranded).isFalse()
            advanceTimeBy(1.seconds)
            expectNoEvents()
        }
    }

    private fun unverifiedSessionService(
        requestDeviceVerificationLambda: () -> Unit = {},
        cancelVerificationLambda: () -> Unit = {},
        startSasVerificationLambda: () -> Unit = {},
    ) = FakeSessionVerificationService(
        initialSessionVerifiedStatus = SessionVerifiedStatus.NotVerified,
        requestDeviceVerificationLambda = requestDeviceVerificationLambda,
        cancelVerificationLambda = cancelVerificationLambda,
        startSasVerificationLambda = startSasVerificationLambda,
        resetLambda = {},
    )
}

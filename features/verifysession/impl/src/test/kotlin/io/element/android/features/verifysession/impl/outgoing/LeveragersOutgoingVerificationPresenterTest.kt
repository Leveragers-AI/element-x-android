/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.verifysession.impl.outgoing

import app.cash.turbine.ReceiveTurbine
import com.google.common.truth.Truth.assertThat
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationState.Step
import io.element.android.libraries.matrix.api.verification.SessionVerificationData
import io.element.android.libraries.matrix.api.verification.SessionVerificationService
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.matrix.api.verification.VerificationFlowState
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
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
        val service = SdkLikeSessionVerificationService()
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            val unanswered = awaitUnansweredRequest()

            unanswered.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            consumeItemsUntilPredicate { it.isResendingRequest }
            val resent = consumeItemsUntilPredicate { it.isRequestSent() }
            assertThat(resent.last().isRequestUnanswered).isFalse()
            // The service says that the previous request is cancelled when the cancellation starts, and again when it ends.
            advanceTimeBy(service.cancellationDuration + 1.seconds)
            assertThat(service.cancelledRequests).isEqualTo(1)
            assertThat(service.sentRequests).isEqualTo(2)

            // The new request is active all the same: its acceptance is heard.
            service.fake.emitVerificationFlowState(VerificationFlowState.DidAcceptVerificationRequest)
            val accepted = consumeItemsUntilPredicate { it.step == Step.Ready }
            assertThat((resent + accepted).none { it.offersToResendCancelledRequest() }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - after a cancellation, sending the request again sends a new one`() = runTest {
        val service = SdkLikeSessionVerificationService()
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            consumeItemsUntilPredicate { it.isRequestSent() }
            advanceTimeBy(1.seconds)
            service.fake.emitVerificationFlowState(VerificationFlowState.DidCancel)
            val cancelled = consumeItemsUntilPredicate { it.offersToResendCancelledRequest() }.last()

            cancelled.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            consumeItemsUntilPredicate { it.isRequestSent() }
            advanceTimeBy(1.seconds)
            assertThat(service.sentRequests).isEqualTo(2)

            // Declined again on the other device: the same state as the last time, and still heard.
            service.fake.emitVerificationFlowState(VerificationFlowState.DidCancel)
            consumeItemsUntilPredicate { it.offersToResendCancelledRequest() }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - after a failure, the request still active in the SDK is cancelled before the new one`() = runTest {
        val service = SdkLikeSessionVerificationService()
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            consumeItemsUntilPredicate { it.isRequestSent() }
            advanceTimeBy(1.seconds)
            service.fake.emitVerificationFlowState(VerificationFlowState.DidFail)
            val failed = consumeItemsUntilPredicate { it.offersToResendCancelledRequest() }.last()

            failed.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            consumeItemsUntilPredicate { it.isRequestSent() }
            advanceTimeBy(1.seconds)
            assertThat(service.cancelledRequests).isEqualTo(1)

            service.fake.emitVerificationFlowState(VerificationFlowState.DidAcceptVerificationRequest)
            consumeItemsUntilPredicate { it.step == Step.Ready }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - sending the request again without network offers to send it again`() = runTest {
        val service = SdkLikeSessionVerificationService()
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            val unanswered = awaitUnansweredRequest()

            // Neither the cancellation nor the new request reaches the homeserver.
            service.isOnline = false
            unanswered.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            val failed = consumeItemsUntilPredicate { it.offersToResendCancelledRequest() }.last()
            assertThat(service.sentRequests).isEqualTo(1)

            // The network is back.
            service.isOnline = true
            failed.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            consumeItemsUntilPredicate { it.isRequestSent() }
            advanceTimeBy(1.seconds)
            assertThat(service.sentRequests).isEqualTo(2)
            service.fake.emitVerificationFlowState(VerificationFlowState.DidAcceptVerificationRequest)
            consumeItemsUntilPredicate { it.step == Step.Ready }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - a cancellation the homeserver leaves unanswered offers to send the request again`() = runTest {
        val service = SdkLikeSessionVerificationService(cancellationDuration = 10.minutes)
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            val unanswered = awaitUnansweredRequest()

            unanswered.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            consumeItemsUntilPredicate { it.isResendingRequest }
            advanceTimeBy(UNANSWERED_REQUEST_DELAY + 1.seconds)
            val stillWaiting = consumeItemsUntilPredicate { it.isRequestUnanswered }.last()
            assertThat(stillWaiting.isResendingRequest).isFalse()
            assertThat(service.sentRequests).isEqualTo(1)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the screen says what to do when the other device falls asleep, and the confirmation completes once it wakes up`() = runTest {
        val service = SdkLikeSessionVerificationService()
        createOutgoingVerificationPresenter(service = service, isBranded = true, showDeviceVerifiedScreen = true).test {
            confirmSymbols(service)
            advanceTimeBy(OTHER_DEVICE_LATE_DELAY - 1.seconds)
            expectNoEvents()
            advanceTimeBy(2.seconds)
            val late = consumeItemsUntilPredicate { it.isOtherDeviceLate }.last()
            assertThat(late.step).isInstanceOf(Step.Verifying::class.java)
            assertThat(service.cancelledRequests).isEqualTo(0)

            // Hours later, the other device wakes up.
            advanceTimeBy(5.hours)
            service.fake.emitVerifiedStatus(SessionVerifiedStatus.Verified)
            service.fake.emitVerificationFlowState(VerificationFlowState.DidFinish)
            consumeItemsUntilPredicate { it.step == Step.Completed }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `present - the request can be sent again when the other device falls asleep`() = runTest {
        val service = SdkLikeSessionVerificationService()
        createOutgoingVerificationPresenter(service = service, isBranded = true).test {
            confirmSymbols(service)
            val late = consumeItemsUntilPredicate { it.isOtherDeviceLate }.last()
            late.eventSink(OutgoingVerificationViewEvent.ResendRequest)
            val resent = consumeItemsUntilPredicate { it.isRequestSent() }.last()
            assertThat(resent.isOtherDeviceLate).isFalse()
            advanceTimeBy(1.seconds)
            assertThat(service.cancelledRequests).isEqualTo(1)
            assertThat(service.sentRequests).isEqualTo(2)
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

    private suspend fun ReceiveTurbine<OutgoingVerificationState>.confirmSymbols(service: SdkLikeSessionVerificationService) {
        consumeItemsUntilPredicate { it.isRequestSent() }
        // The fake service answers after 1 ms.
        delay(1.seconds)
        service.fake.emitVerificationFlowState(VerificationFlowState.DidAcceptVerificationRequest)
        consumeItemsUntilPredicate { it.step == Step.Ready }
        service.fake.emitVerificationFlowState(VerificationFlowState.DidStartSasVerification)
        service.fake.emitVerificationFlowState(VerificationFlowState.DidReceiveVerificationData(SessionVerificationData.Emojis(emptyList())))
        consumeItemsUntilPredicate { it.step is Step.Verifying }.last()
            .eventSink(OutgoingVerificationViewEvent.ConfirmVerification)
        consumeItemsUntilPredicate { (it.step as? Step.Verifying)?.state?.isLoading() == true }
    }

    private suspend fun ReceiveTurbine<OutgoingVerificationState>.awaitUnansweredRequest(): OutgoingVerificationState {
        return consumeItemsUntilPredicate { it.isRequestUnanswered }.last()
    }

    /** Whether the screen waits for the other device to answer the request. */
    private fun OutgoingVerificationState.isRequestSent() = step == Step.AwaitingOtherDeviceResponse && !isResendingRequest

    /** Whether the screen says that the request was cancelled, with the button to send it again. */
    private fun OutgoingVerificationState.offersToResendCancelledRequest() = step == Step.Canceled && !isResendingRequest

    private fun unverifiedSessionService(
        requestDeviceVerificationLambda: () -> Unit = {},
        startSasVerificationLambda: () -> Unit = {},
    ) = FakeSessionVerificationService(
        initialSessionVerifiedStatus = SessionVerifiedStatus.NotVerified,
        requestDeviceVerificationLambda = requestDeviceVerificationLambda,
        startSasVerificationLambda = startSasVerificationLambda,
        resetLambda = {},
    )
}

/**
 * Requests and cancellations as RustSessionVerificationService and the SDK do them, on top of [fake]: a second request is
 * refused while one is active, a cancellation says DidCancel at once then again (DidFail without network) when the
 * homeserver has answered, and a reset goes back to Initial.
 */
private class SdkLikeSessionVerificationService(
    val cancellationDuration: Duration = 5.seconds,
    val fake: FakeSessionVerificationService = FakeSessionVerificationService(
        initialSessionVerifiedStatus = SessionVerifiedStatus.NotVerified,
        requestDeviceVerificationLambda = {},
        startSasVerificationLambda = {},
        approveVerificationLambda = {},
        resetLambda = {},
    ),
) : SessionVerificationService by fake {
    var isOnline = true
    var sentRequests = 0
        private set
    var cancelledRequests = 0
        private set
    private var isRequestActive = false

    override suspend fun requestDeviceVerification() {
        fake.requestDeviceVerification()
        if (!isOnline) {
            fake.emitVerificationFlowState(VerificationFlowState.DidFail)
            return
        }
        // The other device gets the request even when the SDK then refuses it.
        sentRequests++
        if (isRequestActive) {
            fake.emitVerificationFlowState(VerificationFlowState.DidFail)
        } else {
            isRequestActive = true
        }
    }

    override suspend fun cancelVerification() {
        if (isRequestActive) {
            isRequestActive = false
            cancelledRequests++
            fake.emitVerificationFlowState(VerificationFlowState.DidCancel)
        }
        delay(cancellationDuration)
        fake.emitVerificationFlowState(if (isOnline) VerificationFlowState.DidCancel else VerificationFlowState.DidFail)
    }

    override suspend fun reset(cancelAnyPendingVerificationAttempt: Boolean) {
        fake.reset(cancelAnyPendingVerificationAttempt)
        fake.emitVerificationFlowState(VerificationFlowState.Initial)
    }
}

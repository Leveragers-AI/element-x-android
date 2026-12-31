/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.features.verifysession.impl.outgoing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import io.element.android.libraries.matrix.api.verification.SessionVerificationService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.Duration.Companion.seconds
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationStateMachine.Event as StateMachineEvent
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationStateMachine.State as StateMachineState

/** Leveragers: how long the request waits for the other device before the screen offers to send it again, as in the iOS app. */
internal val UNANSWERED_REQUEST_DELAY = 45.seconds

/** Leveragers: how long the other device has to confirm the symbols, once confirmed here, before the screen says what to do. */
internal val OTHER_DEVICE_LATE_DELAY = 15.seconds

/**
 * Leveragers: what the confirmation of this device by another one adds to Element's flow, as on Element Web and in the
 * iOS app: the symbols are asked for as soon as the other device accepts (no "Start" to tap), the screen says so when
 * the other device leaves the request unanswered or falls asleep before confirming, and the request can be sent again.
 */
internal class LeveragersVerificationFlow(
    val isRequestUnanswered: Boolean,
    val isOtherDeviceLate: Boolean,
    val isResendingRequest: Boolean,
    /** How many times the request was sent again: OutgoingVerificationPresenter starts over each time it changes. */
    val resendCount: Int,
    val resendRequest: () -> Unit,
    val onRequestSent: () -> Unit,
) {
    companion object {
        val NONE = LeveragersVerificationFlow(
            isRequestUnanswered = false,
            isOtherDeviceLate = false,
            isResendingRequest = false,
            resendCount = 0,
            resendRequest = {},
            onRequestSent = {},
        )
    }
}

@Composable
internal fun leveragersVerificationFlow(
    machineState: StateMachineState?,
    dispatch: (StateMachineEvent) -> Unit,
): LeveragersVerificationFlow {
    val latestDispatch by rememberUpdatedState(dispatch)
    var resendCount by remember { mutableIntStateOf(0) }
    var isResendingRequest by remember { mutableStateOf(false) }
    var isRequestUnanswered by remember { mutableStateOf(false) }

    // Counted while the previous request is being cancelled too: without an answer from the homeserver, the screen offers
    // to send the request again rather than waiting without end.
    val isWaiting = isResendingRequest || machineState is StateMachineState.RequestingVerification
    LaunchedEffect(isWaiting, isResendingRequest, resendCount) {
        isRequestUnanswered = false
        if (isWaiting) {
            delay(UNANSWERED_REQUEST_DELAY)
            isRequestUnanswered = true
        }
    }

    // The confirmation goes on meanwhile: it completes by itself if the other device wakes up.
    val isWaitingForConfirmation = (machineState as? StateMachineState.Verifying.Replying)?.accept == true
    var isOtherDeviceLate by remember { mutableStateOf(false) }
    LaunchedEffect(isWaitingForConfirmation) {
        isOtherDeviceLate = false
        if (isWaitingForConfirmation) {
            delay(OTHER_DEVICE_LATE_DELAY)
            isOtherDeviceLate = true
        }
    }

    // As on Element Web: once the other device accepts, the symbols come without an extra tap.
    LaunchedEffect(machineState) {
        if (machineState == StateMachineState.VerificationRequestAccepted) {
            latestDispatch(StateMachineEvent.StartSasVerification)
        }
    }

    return LeveragersVerificationFlow(
        isRequestUnanswered = isRequestUnanswered,
        isOtherDeviceLate = isWaitingForConfirmation && isOtherDeviceLate,
        isResendingRequest = isResendingRequest && !isRequestUnanswered,
        resendCount = resendCount,
        resendRequest = {
            isRequestUnanswered = false
            isResendingRequest = true
            resendCount++
        },
        onRequestSent = { isResendingRequest = false },
    )
}

/**
 * Leveragers: before sending the request again, waits for the end of the cancellation of the previous one, then takes
 * [stateMachine] back to its initial state. Also needed when the screen already says that the request was cancelled: after
 * a failure it can still be active in the SDK, which refuses a second one.
 *
 * To be called while nothing observes the service: it says DidCancel as soon as the cancellation starts, then again (or
 * DidFail without network) once the homeserver has answered, and the state machine would take it for the new request's.
 * Whatever the outcome the new request can go: without network it fails too, and the screen offers to send it again.
 */
internal suspend fun SessionVerificationService.cancelPreviousRequest(
    stateMachine: OutgoingVerificationStateMachine,
    machineState: () -> StateMachineState?,
) {
    cancelVerification()
    if (machineState() != StateMachineState.Canceled) {
        stateMachine.dispatch(StateMachineEvent.DidCancel)
        snapshotFlow(machineState).first { it == StateMachineState.Canceled }
    }
    // Resets the service too: its StateFlow would otherwise drop a DidCancel or a DidFail of the new request, equal to the last one.
    stateMachine.dispatch(StateMachineEvent.Reset)
    snapshotFlow(machineState).first { it == StateMachineState.Initial }
}

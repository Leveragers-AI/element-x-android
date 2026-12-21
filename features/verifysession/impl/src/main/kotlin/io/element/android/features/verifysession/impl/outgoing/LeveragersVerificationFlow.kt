/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.verifysession.impl.outgoing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.element.android.libraries.matrix.api.verification.VerificationRequest
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationStateMachine.Event as StateMachineEvent
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationStateMachine.State as StateMachineState

/** Leveragers: how long the request waits for the other device before the screen offers to send it again, as in the iOS app. */
internal val UNANSWERED_REQUEST_DELAY = 45.seconds

/**
 * Leveragers: what the confirmation of this device by another one adds to Element's flow, as on Element Web and in the
 * iOS app: the symbols are asked for as soon as the other device accepts (no "Start" to tap), the screen says so when
 * the other device leaves the request unanswered, and the request can be sent again.
 */
internal class LeveragersVerificationFlow(
    val isRequestUnanswered: Boolean,
    val isResendingRequest: Boolean,
    val resendRequest: () -> Unit,
) {
    companion object {
        val NONE = LeveragersVerificationFlow(isRequestUnanswered = false, isResendingRequest = false, resendRequest = {})
    }
}

@Composable
internal fun leveragersVerificationFlow(
    verificationRequest: VerificationRequest.Outgoing,
    machineState: StateMachineState?,
    dispatch: (StateMachineEvent) -> Unit,
): LeveragersVerificationFlow {
    val latestDispatch by rememberUpdatedState(dispatch)
    var isResendingRequest by remember { mutableStateOf(false) }
    var isRequestUnanswered by remember { mutableStateOf(false) }

    val isRequesting = machineState is StateMachineState.RequestingVerification
    LaunchedEffect(isRequesting) {
        isRequestUnanswered = false
        if (isRequesting) {
            isResendingRequest = false
            delay(UNANSWERED_REQUEST_DELAY)
            isRequestUnanswered = true
        }
    }

    LaunchedEffect(machineState) {
        when (machineState) {
            // As on Element Web: once the other device accepts, the symbols come without an extra tap.
            StateMachineState.VerificationRequestAccepted -> latestDispatch(StateMachineEvent.StartSasVerification)
            // Sending the request again: once the previous one is cancelled, back to the start, then a new request.
            StateMachineState.Canceled -> if (isResendingRequest) latestDispatch(StateMachineEvent.Reset)
            StateMachineState.Initial -> if (isResendingRequest) latestDispatch(StateMachineEvent.RequestVerification(verificationRequest))
            else -> Unit
        }
    }

    return LeveragersVerificationFlow(
        isRequestUnanswered = isRequestUnanswered,
        isResendingRequest = isResendingRequest,
        resendRequest = {
            isResendingRequest = true
            dispatch(if (machineState == StateMachineState.Canceled) StateMachineEvent.Reset else StateMachineEvent.Cancel)
        },
    )
}

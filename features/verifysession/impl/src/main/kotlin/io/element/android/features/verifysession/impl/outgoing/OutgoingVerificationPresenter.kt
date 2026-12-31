/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.features.verifysession.impl.outgoing

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.freeletics.flowredux.compose.rememberStateAndDispatch
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.encryption.EncryptionService
import io.element.android.libraries.matrix.api.verification.SessionVerificationService
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.matrix.api.verification.VerificationFlowState
import io.element.android.libraries.matrix.api.verification.VerificationRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import timber.log.Timber
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationStateMachine.Event as StateMachineEvent
import io.element.android.features.verifysession.impl.outgoing.OutgoingVerificationStateMachine.State as StateMachineState

@AssistedInject
class OutgoingVerificationPresenter(
    @Assisted private val showDeviceVerifiedScreen: Boolean,
    @Assisted private val verificationRequest: VerificationRequest.Outgoing,
    @Assisted isBranded: Boolean,
    private val sessionVerificationService: SessionVerificationService,
    encryptionService: EncryptionService,
) : Presenter<OutgoingVerificationState> {
    @AssistedFactory
    fun interface Factory {
        fun create(
            verificationRequest: VerificationRequest.Outgoing,
            showDeviceVerifiedScreen: Boolean,
            isBranded: Boolean,
        ): OutgoingVerificationPresenter
    }

    /** Leveragers: the confirmation of this device by another one, as on Element Web (OutgoingVerificationEntryPoint.Params.isBranded). */
    private val isBranded = isBranded && verificationRequest is VerificationRequest.Outgoing.CurrentSession

    private val stateMachine = OutgoingVerificationStateMachine(
        sessionVerificationService = sessionVerificationService,
        encryptionService = encryptionService,
    )

    @Composable
    override fun present(): OutgoingVerificationState {
        val stateAndDispatch = stateMachine.rememberStateAndDispatch()

        val sessionVerifiedStatus by sessionVerificationService.sessionVerifiedStatus.collectAsState()
        val step by remember {
            derivedStateOf {
                when (verificationRequest) {
                    is VerificationRequest.Outgoing.CurrentSession -> {
                        when (sessionVerifiedStatus) {
                            SessionVerifiedStatus.Unknown -> OutgoingVerificationState.Step.Loading
                            SessionVerifiedStatus.NotVerified -> {
                                stateAndDispatch.state.value.toVerificationStep()
                            }
                            SessionVerifiedStatus.Verified -> {
                                if (stateAndDispatch.state.value != StateMachineState.Initial || showDeviceVerifiedScreen) {
                                    // The user has verified the session, we need to show the success screen
                                    OutgoingVerificationState.Step.Completed
                                } else {
                                    // Automatic verification, which can happen on freshly created account, in this case, skip the screen
                                    OutgoingVerificationState.Step.Exit
                                }
                            }
                        }
                    }
                    is VerificationRequest.Outgoing.User -> stateAndDispatch.state.value.toVerificationStep()
                }
            }
        }

        val leveragersFlow = if (isBranded) {
            leveragersVerificationFlow(
                machineState = stateAndDispatch.state.value,
                dispatch = stateAndDispatch.dispatchAction,
            )
        } else {
            LeveragersVerificationFlow.NONE
        }

        // Start this after observing state machine
        // Leveragers: and again each time the request is sent again, which stops the previous observation of the service.
        LaunchedEffect(leveragersFlow.resendCount) {
            if (leveragersFlow.resendCount == 0) {
                // Force reset, just in case the service was left in a broken state
                sessionVerificationService.reset(cancelAnyPendingVerificationAttempt = true)
            } else {
                sessionVerificationService.cancelPreviousRequest(stateMachine) { stateAndDispatch.state.value }
            }

            observeVerificationService()

            // Leveragers: as on Element Web, choosing the other device sends the request, no extra tap needed.
            if (isBranded) {
                snapshotFlow { step }.first { it != OutgoingVerificationState.Step.Loading }
                if (step == OutgoingVerificationState.Step.Initial) {
                    stateMachine.dispatch(StateMachineEvent.RequestVerification(verificationRequest))
                }
                leveragersFlow.onRequestSent()
            }
        }

        fun handleEvent(event: OutgoingVerificationViewEvent) {
            Timber.d("Verification user action: ${event::class.simpleName}")
            val stateMachineEvent = when (event) {
                // Just relay the event to the state machine
                OutgoingVerificationViewEvent.RequestVerification -> StateMachineEvent.RequestVerification(verificationRequest)
                OutgoingVerificationViewEvent.StartSasVerification -> StateMachineEvent.StartSasVerification
                OutgoingVerificationViewEvent.ConfirmVerification -> StateMachineEvent.AcceptChallenge
                OutgoingVerificationViewEvent.DeclineVerification -> StateMachineEvent.DeclineChallenge
                OutgoingVerificationViewEvent.Cancel -> StateMachineEvent.Cancel
                OutgoingVerificationViewEvent.Reset -> StateMachineEvent.Reset
                OutgoingVerificationViewEvent.ResendRequest -> {
                    leveragersFlow.resendRequest()
                    return
                }
            }
            stateAndDispatch.dispatchAction(stateMachineEvent)
        }
        return OutgoingVerificationState(
            step = step,
            request = verificationRequest,
            isBranded = isBranded,
            isRequestUnanswered = leveragersFlow.isRequestUnanswered,
            isOtherDeviceLate = leveragersFlow.isOtherDeviceLate,
            isResendingRequest = leveragersFlow.isResendingRequest,
            eventSink = ::handleEvent,
        )
    }

    private fun StateMachineState?.toVerificationStep(): OutgoingVerificationState.Step =
        when (val machineState = this) {
            StateMachineState.Initial, null -> {
                OutgoingVerificationState.Step.Initial
            }
            is StateMachineState.RequestingVerification,
            is StateMachineState.StartingSasVerification,
            StateMachineState.SasVerificationStarted -> {
                OutgoingVerificationState.Step.AwaitingOtherDeviceResponse
            }

            StateMachineState.VerificationRequestAccepted -> {
                OutgoingVerificationState.Step.Ready
            }

            is StateMachineState.Canceled -> {
                OutgoingVerificationState.Step.Canceled
            }

            is StateMachineState.Verifying -> {
                val async = when (machineState) {
                    is StateMachineState.Verifying.Replying -> AsyncData.Loading()
                    is StateMachineState.Verifying.ChallengeReceived -> AsyncData.Uninitialized
                }
                OutgoingVerificationState.Step.Verifying(machineState.data, async)
            }

            StateMachineState.Completed -> {
                OutgoingVerificationState.Step.Completed
            }

            StateMachineState.Exit -> {
                OutgoingVerificationState.Step.Exit
            }
        }

    private fun CoroutineScope.observeVerificationService() {
        sessionVerificationService.verificationFlowState
            .onEach { Timber.d("Verification flow state: ${it::class.simpleName}") }
            .onEach { verificationAttemptState ->
                when (verificationAttemptState) {
                    VerificationFlowState.Initial -> stateMachine.dispatch(StateMachineEvent.Reset)
                    VerificationFlowState.DidAcceptVerificationRequest -> {
                        stateMachine.dispatch(StateMachineEvent.DidAcceptVerificationRequest)
                    }
                    VerificationFlowState.DidStartSasVerification -> {
                        stateMachine.dispatch(StateMachineEvent.DidStartSasVerification)
                    }
                    is VerificationFlowState.DidReceiveVerificationData -> {
                        stateMachine.dispatch(StateMachineEvent.DidReceiveChallenge(verificationAttemptState.data))
                    }
                    VerificationFlowState.DidFinish -> {
                        stateMachine.dispatch(StateMachineEvent.DidAcceptChallenge)
                    }
                    VerificationFlowState.DidCancel -> {
                        stateMachine.dispatch(StateMachineEvent.DidCancel)
                    }
                    VerificationFlowState.DidFail -> {
                        stateMachine.dispatch(StateMachineEvent.DidFail)
                    }
                }
            }
            .launchIn(this)
    }
}

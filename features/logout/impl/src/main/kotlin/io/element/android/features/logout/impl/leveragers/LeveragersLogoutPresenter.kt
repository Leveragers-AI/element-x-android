/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.logout.impl.leveragers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.logout.api.direct.DirectLogoutEvent
import io.element.android.features.logout.api.direct.DirectLogoutState
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.encryption.LeveragersRecoverySetup
import io.element.android.libraries.workmanager.api.WorkManagerScheduler
import kotlinx.coroutines.launch

/** Leveragers: signing out now may lose messages, the user has to confirm it. */
data object ConfirmingUnsavedKeys : AsyncAction.Confirming

/**
 * Leveragers: the sign-out from the settings, a plain confirmation whatever the state of the recovery and of the backup
 * (LeveragersConfig.MENTIONS_RECOVERY_KEY). What the other devices need is sent before leaving, without asking. When it
 * could not be, nothing is erased before the user has been warned.
 */
@Inject
class LeveragersLogoutPresenter(
    private val matrixClient: MatrixClient,
    private val recoverySetup: LeveragersRecoverySetup,
    private val workManagerScheduler: WorkManagerScheduler,
) : Presenter<DirectLogoutState> {
    @Composable
    override fun present(): DirectLogoutState {
        val coroutineScope = rememberCoroutineScope()
        var logoutAction by remember { mutableStateOf<AsyncAction<Unit>>(AsyncAction.ConfirmingNoParams) }

        fun logout(ignoreSdkError: Boolean) {
            if (logoutAction.isLoading()) return
            logoutAction = AsyncAction.Loading
            coroutineScope.launch {
                // Already done, or tried, when the user insists after the warning.
                if (!ignoreSdkError && !recoverySetup.finishBeforeSignOut()) {
                    logoutAction = ConfirmingUnsavedKeys
                    return@launch
                }
                logoutAction = runCatchingExceptions {
                    // Cancel any pending work (e.g. notification sync)
                    workManagerScheduler.cancel(matrixClient.sessionId)
                    matrixClient.logout(userInitiated = true, ignoreSdkError = ignoreSdkError)
                }.fold(
                    onSuccess = { AsyncAction.Success(Unit) },
                    // Insisting erases the keys, and those received since the check may not be saved: the same warning.
                    onFailure = { if (ignoreSdkError) AsyncAction.Failure(it) else ConfirmingUnsavedKeys },
                )
            }
        }

        fun handleEvent(event: DirectLogoutEvent) {
            when (event) {
                is DirectLogoutEvent.Logout -> logout(event.ignoreSdkError)
                DirectLogoutEvent.CloseDialogs -> logoutAction = AsyncAction.Uninitialized
            }
        }

        return DirectLogoutState(
            logoutAction = logoutAction,
            eventSink = ::handleEvent,
        )
    }
}

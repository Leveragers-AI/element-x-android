/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.logout.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.features.logout.api.direct.DirectLogoutEvent
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.matrix.api.encryption.BackupState
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.test.AN_EXCEPTION
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.encryption.FakeEncryptionService
import io.element.android.libraries.matrix.test.encryption.FakeLeveragersRecoverySetup
import io.element.android.libraries.workmanager.test.FakeWorkManagerScheduler
import io.element.android.tests.testutils.test
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Test

class LeveragersLogoutPresenterTest {
    private val steps = mutableListOf<String>()
    private val encryptionService = FakeEncryptionService()
    private var logoutFailure: Exception? = null

    @Test
    fun `present - the same plain confirmation for each state of the recovery`() = runTest {
        for (recoveryState in RecoveryState.entries) {
            for (backupState in BackupState.entries) {
                encryptionService.emitRecoveryState(recoveryState)
                encryptionService.emitBackupState(backupState)
                aPresenter().test {
                    assertThat(awaitItem().logoutAction).isEqualTo(AsyncAction.ConfirmingNoParams)
                    expectNoEvents()
                }
            }
        }
        assertThat(steps).isEmpty()
    }

    @Test
    fun `present - the setup is finished before leaving, and a second tap does nothing`() = runTest {
        aPresenter().test {
            val state = awaitItem()
            state.eventSink(DirectLogoutEvent.Logout(ignoreSdkError = false, skipConfirmation = false))
            state.eventSink(DirectLogoutEvent.Logout(ignoreSdkError = false, skipConfirmation = false))
            assertThat(awaitItem().logoutAction).isEqualTo(AsyncAction.Loading)
            assertThat(awaitItem().logoutAction).isEqualTo(AsyncAction.Success(Unit))
        }
        assertThat(steps).containsExactly("setup", "logout, ignoring errors: false").inOrder()
    }

    @Test
    fun `present - after a failure, insisting signs out without waiting again`() = runTest {
        logoutFailure = AN_EXCEPTION
        aPresenter().test {
            awaitItem().eventSink(DirectLogoutEvent.Logout(ignoreSdkError = false, skipConfirmation = false))
            assertThat(awaitItem().logoutAction).isEqualTo(AsyncAction.Loading)
            val failed = awaitItem()
            assertThat(failed.logoutAction).isEqualTo(AsyncAction.Failure(AN_EXCEPTION))
            logoutFailure = null
            failed.eventSink(DirectLogoutEvent.Logout(ignoreSdkError = true, skipConfirmation = false))
            assertThat(awaitItem().logoutAction).isEqualTo(AsyncAction.Loading)
            assertThat(awaitItem().logoutAction).isEqualTo(AsyncAction.Success(Unit))
        }
        assertThat(steps).containsExactly("setup", "logout, ignoring errors: false", "logout, ignoring errors: true").inOrder()
    }

    private fun aPresenter() = LeveragersLogoutPresenter(
        matrixClient = FakeMatrixClient(encryptionService = encryptionService).apply {
            logoutLambda = { ignoreSdkError, _ ->
                steps += "logout, ignoring errors: $ignoreSdkError"
                logoutFailure?.let { throw it }
            }
        },
        recoverySetup = FakeLeveragersRecoverySetup(
            finishBeforeSignOutLambda = {
                delay(1_000)
                steps += "setup"
            },
        ),
        workManagerScheduler = FakeWorkManagerScheduler(cancelLambda = { _, _ -> }),
    )
}

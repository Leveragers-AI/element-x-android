/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.element.android.libraries.matrix.impl.encryption

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.encryption.BackupState
import io.element.android.libraries.matrix.api.encryption.BackupUploadState
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.encryption.SteadyStateException
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.matrix.test.encryption.FakeEncryptionService
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

/** Leveragers: silent recovery setup, taken up again until it is done, and after "Reset identity" (SilentRecoverySetup.kt). */
class SilentRecoverySetupTest {
    /** What the homeserver has: it outlives the app. */
    private val server = FakeRecoveryAccountServer()
    private val identityOrigin = FakeIdentityOrigin()
    private var refusal: Exception? = null
    private var enableRecoveryCalls = 0
    private val encryptionService = FakeEncryptionService(
        enableRecoveryLambda = { _, _ ->
            enableRecoveryCalls++
            refusal?.let { Result.failure(it) } ?: Result.success("EsTc new key").also { server.hasKey = true }
        },
    )
    private val verificationService = FakeSessionVerificationService()
    private val isInForeground = MutableStateFlow(true)
    private var hasDevices: Result<Boolean> = Result.success(false)
    private var resumedCopies = 0
    private var flushKeyCopies: suspend () -> Boolean = { true }

    @Test
    fun `a new account gets its recovery once it is verified and its backup is made`() = runTest {
        val setup = aSilentRecoverySetup()
        setup.onSessionStarted()
        settle()
        assertThat(setup.holdsBackRecoveryBanner.value).isTrue()
        // What a real phone reports for a brand-new account: "not verified" for an instant, then "verified".
        verificationService.emitVerifiedStatus(SessionVerifiedStatus.NotVerified)
        settle()
        assertThat(setup.holdsBackRecoveryBanner.value).isFalse()
        verificationService.emitVerifiedStatus(SessionVerifiedStatus.Verified)
        encryptionService.emitRecoveryState(RecoveryState.DISABLED)
        encryptionService.emitBackupState(BackupState.CREATING)
        settle()
        assertThat(setup.holdsBackRecoveryBanner.value).isTrue()
        assertThat(enableRecoveryCalls).isEqualTo(0)

        server.backup = ServerKeyBackup("1", count = 0)
        encryptionService.emitBackupState(BackupState.ENABLED)
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(1)
        assertThat(server.deletedBackups).isEmpty()
        assertThat(setup.holdsBackRecoveryBanner.value).isFalse()
    }

    @Test
    fun `a setup cut before the key is taken up again at the next opening`() = runTest {
        givenUnfinishedSetup()
        // The app is killed while it waits for the backup.
        encryptionService.emitBackupState(BackupState.CREATING)
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(0)

        encryptionService.emitBackupState(BackupState.ENABLED)
        isInForeground.value = false
        isInForeground.value = true
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(1)
    }

    @Test
    fun `a refused setup is taken up again, when the app is back or started again, and only until it is done`() = runTest {
        givenUnfinishedSetup()
        refusal = IOException("503")
        val setup = aSilentRecoverySetup()
        setup.onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(1)
        assertThat(setup.holdsBackRecoveryBanner.value).isFalse()

        isInForeground.value = false
        settle()
        isInForeground.value = true
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(2)

        refusal = null
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(3)
        // What the phone knows may be late: the homeserver already has the key.
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(3)
    }

    @Test
    fun `nothing happens while the homeserver or the devices are unknown, then the setup is finished`() = runTest {
        givenUnfinishedSetup()
        hasDevices = Result.failure(IOException("offline"))
        aSilentRecoverySetup().onSessionStarted()
        settle()
        hasDevices = Result.success(false)
        server.failure = IOException("offline")
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(0)

        server.failure = null
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(1)
    }

    @Test
    fun `an account that already has its recovery is left alone`() = runTest {
        givenUnfinishedSetup()
        encryptionService.emitRecoveryState(RecoveryState.ENABLED)
        aSilentRecoverySetup().onSessionStarted()
        settle()
        encryptionService.emitRecoveryState(RecoveryState.INCOMPLETE)
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(0)
    }

    @Test
    fun `a device confirmed by another one leaves the account alone`() = runTest {
        givenUnfinishedSetup()
        hasDevices = Result.success(true)
        val setup = aSilentRecoverySetup()
        setup.onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(0)
        assertThat(setup.holdsBackRecoveryBanner.value).isFalse()
    }

    @Test
    fun `the device that created the identity finishes the setup even after another one has joined`() = runTest {
        givenUnfinishedSetup()
        refusal = IOException("cut")
        aSilentRecoverySetup().onSessionStarted()
        settle()
        refusal = null
        hasDevices = Result.success(true)
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(2)
        assertThat(server.hasKey).isTrue()
    }

    @Test
    fun `recovery turned off by hand stays off`() = runTest {
        givenUnfinishedSetup()
        server.isTurnedOff = true
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(0)
    }

    @Test
    fun `a backup with messages that this device can't open is never touched`() = runTest {
        givenUnfinishedSetup()
        encryptionService.emitBackupState(BackupState.UNKNOWN)
        server.backup = ServerKeyBackup("1", count = 12)
        aSilentRecoverySetup().onSessionStarted()
        waitForBackup()
        assertThat(enableRecoveryCalls).isEqualTo(0)
        assertThat(server.deletedBackups).isEmpty()
    }

    @Test
    fun `an empty backup whose key is lost is replaced`() = runTest {
        givenUnfinishedSetup()
        encryptionService.emitBackupState(BackupState.UNKNOWN)
        server.backup = ServerKeyBackup("1", count = 0)
        aSilentRecoverySetup().onSessionStarted()
        waitForBackup()
        assertThat(server.deletedBackups).containsExactly("1")
        assertThat(enableRecoveryCalls).isEqualTo(1)
    }

    @Test
    fun `without any backup, recovery makes one`() = runTest {
        givenUnfinishedSetup()
        encryptionService.emitBackupState(BackupState.UNKNOWN)
        server.backup = null
        aSilentRecoverySetup().onSessionStarted()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(0)
        waitForBackup()
        assertThat(server.deletedBackups).isEmpty()
        assertThat(enableRecoveryCalls).isEqualTo(1)
    }

    @Test
    fun `an empty backup is left alone while the state of this device isn't settled`() = runTest {
        givenUnfinishedSetup()
        server.backup = ServerKeyBackup("1", count = 0)
        for (state in BackupState.entries - setOf(BackupState.UNKNOWN, BackupState.ENABLED)) {
            encryptionService.emitBackupState(state)
            aSilentRecoverySetup().onSessionStarted()
            waitForBackup()
        }
        assertThat(server.deletedBackups).isEmpty()
        assertThat(enableRecoveryCalls).isEqualTo(0)
    }

    @Test
    fun `identity reset sets recovery up once, even reported twice or during the check at the opening`() = runTest {
        // An existing account that never confirmed this device, then resets its identity.
        hasDevices = Result.success(true)
        val setup = aSilentRecoverySetup()
        setup.onSessionStarted()
        verificationService.emitVerifiedStatus(SessionVerifiedStatus.NotVerified)
        settle()
        hasDevices = Result.success(false)
        givenUnfinishedSetup()
        setup.onIdentityReset()
        setup.onIdentityReset()
        assertThat(setup.holdsBackRecoveryBanner.value).isTrue()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(1)
        assertThat(identityOrigin.isCreatedHere()).isTrue()
        assertThat(setup.holdsBackRecoveryBanner.value).isFalse()
    }

    @Test
    fun `a failed setup after a reset releases the banner`() = runTest {
        givenUnfinishedSetup()
        refusal = IOException("no")
        val setup = aSilentRecoverySetup()
        setup.onIdentityReset()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(1)
        assertThat(setup.holdsBackRecoveryBanner.value).isFalse()
    }

    @Test
    fun `the copy that is still to send goes at each start, once`() = runTest {
        val setup = aSilentRecoverySetup()
        setup.onSessionStarted()
        setup.onSessionStarted()
        settle()
        assertThat(resumedCopies).isEqualTo(1)
    }

    @Test
    fun `without a recipient nothing happens`() = runTest {
        givenUnfinishedSetup()
        val setup = aSilentRecoverySetup(isEnabled = false)
        setup.onSessionStarted()
        setup.onIdentityReset()
        assertThat(setup.holdsBackRecoveryBanner.value).isFalse()
        settle()
        assertThat(enableRecoveryCalls).isEqualTo(0)
        assertThat(resumedCopies).isEqualTo(0)
    }

    /** Verified, with a backup this device opens, and no recovery key. */
    private suspend fun givenUnfinishedSetup() {
        server.backup = ServerKeyBackup("1", count = 12)
        verificationService.emitVerifiedStatus(SessionVerifiedStatus.Verified)
        encryptionService.emitBackupState(BackupState.ENABLED)
        encryptionService.emitRecoveryState(RecoveryState.DISABLED)
    }

    /** An account whose recovery is set up, and whose message keys all reach the backup. */
    private suspend fun givenFinishedSetup() {
        givenUnfinishedSetup()
        server.hasKey = true
        encryptionService.emitRecoveryState(RecoveryState.ENABLED)
        encryptionService.givenWaitForBackupUploadSteadyStateFlow(flowOf(BackupUploadState.Waiting, BackupUploadState.Done))
    }

    @Test
    fun `signing out finishes the setup, then waits for the copy of the key and for the backup`() = runTest {
        val steps = mutableListOf<String>()
        flushKeyCopies = {
            steps += "copies, key created: ${server.hasKey}"
            true
        }
        encryptionService.givenWaitForBackupUploadSteadyStateFlow(
            flow {
                emit(BackupUploadState.Waiting)
                delay(1_000)
                steps += "message keys"
                emit(BackupUploadState.Done)
            }
        )
        givenUnfinishedSetup()
        // The SDK reports the new state a moment after the key is created.
        backgroundScope.launch {
            delay(500)
            encryptionService.emitRecoveryState(RecoveryState.ENABLED)
        }

        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isTrue()

        assertThat(enableRecoveryCalls).isEqualTo(1)
        assertThat(steps).containsExactly("copies, key created: false", "copies, key created: true", "message keys").inOrder()
        assertThat(currentTime).isEqualTo(1_500)
    }

    @Test
    fun `signing out with everything already saved does not wait`() = runTest {
        givenFinishedSetup()
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isTrue()
        assertThat(enableRecoveryCalls).isEqualTo(0)
        assertThat(currentTime).isEqualTo(0)
    }

    @Test
    fun `signing out never waits more than 15 seconds, and then not everything is saved`() = runTest {
        givenFinishedSetup()
        flushKeyCopies = { awaitCancellation() }
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
        assertThat(currentTime).isEqualTo(15_000)

        // Nor when the message keys are still leaving.
        flushKeyCopies = { true }
        encryptionService.givenWaitForBackupUploadSteadyStateFlow(
            flow {
                emit(BackupUploadState.Waiting)
                awaitCancellation()
            }
        )
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
        assertThat(currentTime).isEqualTo(30_000)

        // Nor when the state of the recovery never comes.
        encryptionService.emitRecoveryState(RecoveryState.UNKNOWN)
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
        assertThat(currentTime).isEqualTo(45_000)
        assertThat(enableRecoveryCalls).isEqualTo(0)
    }

    @Test
    fun `signing out before the device is confirmed, or with a refusal, says that not everything is saved`() = runTest {
        givenFinishedSetup()
        encryptionService.emitRecoveryState(RecoveryState.DISABLED)
        server.hasKey = false
        verificationService.emitVerifiedStatus(SessionVerifiedStatus.NotVerified)
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
        assertThat(enableRecoveryCalls).isEqualTo(0)

        verificationService.emitVerifiedStatus(SessionVerifiedStatus.Verified)
        refusal = IllegalStateException("refused")
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
        assertThat(enableRecoveryCalls).isEqualTo(1)
        assertThat(currentTime).isLessThan(5_000)
    }

    @Test
    fun `a key whose creation failed half way is never taken for a saved one`() = runTest {
        givenFinishedSetup()
        encryptionService.emitRecoveryState(RecoveryState.DISABLED)
        server.hasKey = false
        refusal = IOException("cut")
        val setup = aSilentRecoverySetup()
        assertThat(setup.finishBeforeSignOut()).isFalse()

        // The homeserver got the key, the phone never did.
        server.hasKey = true
        encryptionService.emitRecoveryState(RecoveryState.ENABLED)
        assertThat(setup.finishBeforeSignOut()).isFalse()
    }

    @Test
    fun `signing out says that not everything is saved when the recovery is incomplete`() = runTest {
        givenFinishedSetup()
        encryptionService.emitRecoveryState(RecoveryState.INCOMPLETE)
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
    }

    @Test
    fun `signing out says that not everything is saved when the backup is off`() = runTest {
        givenFinishedSetup()
        encryptionService.emitBackupState(BackupState.UNKNOWN)
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
    }

    @Test
    fun `signing out says that not everything is saved when the copy of the key is refused, or can't be read`() = runTest {
        givenFinishedSetup()
        flushKeyCopies = { false }
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
        flushKeyCopies = { throw IOException("unreadable") }
        assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
    }

    @Test
    fun `signing out says that not everything is saved when the message keys don't reach the backup`() = runTest {
        givenFinishedSetup()
        val ends = listOf(BackupUploadState.Error, BackupUploadState.SteadyException(SteadyStateException.Connection("offline")))
        for (end in ends) {
            encryptionService.givenWaitForBackupUploadSteadyStateFlow(flowOf(BackupUploadState.Waiting, end))
            assertThat(aSilentRecoverySetup().finishBeforeSignOut()).isFalse()
        }
    }

    private fun TestScope.settle() {
        advanceTimeBy(10)
        runCurrent()
    }

    private fun TestScope.waitForBackup() {
        advanceTimeBy(SilentRecoverySetup.BACKUP_WAIT_MILLIS)
        settle()
    }

    /** A start of the app. */
    private fun TestScope.aSilentRecoverySetup(isEnabled: Boolean = true) = SilentRecoverySetup(
        isEnabled = isEnabled,
        sessionVerificationService = verificationService,
        encryptionService = encryptionService,
        server = server,
        identityOrigin = identityOrigin,
        hasDevicesToVerifyAgainst = { hasDevices },
        resumeKeyCopy = { resumedCopies++ },
        flushKeyCopies = { flushKeyCopies() },
        isInForeground = isInForeground,
        sessionCoroutineScope = backgroundScope,
    )

    private class FakeRecoveryAccountServer : RecoveryAccountServer {
        var hasKey = false
        var isTurnedOff = false
        var backup: ServerKeyBackup? = null
        var failure: Exception? = null
        val deletedBackups = mutableListOf<String>()

        override suspend fun hasRecoveryKey(): Boolean {
            failure?.let { throw it }
            return hasKey
        }

        override suspend fun isWithoutRecoveryByAccident() = !hasRecoveryKey() && !isTurnedOff

        override suspend fun keyBackup() = backup

        override suspend fun deleteKeyBackup(version: String) {
            deletedBackups += version
            backup = null
        }
    }

    private class FakeIdentityOrigin : IdentityOrigin {
        private var isCreatedHere = false

        override fun isCreatedHere() = isCreatedHere

        override fun setCreatedHere() {
            isCreatedHere = true
        }
    }
}

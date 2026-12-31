/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.encryption

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.appconfig.LeveragersConfig
import io.element.android.libraries.core.coroutine.mapState
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.encryption.BackupState
import io.element.android.libraries.matrix.api.encryption.BackupUploadState
import io.element.android.libraries.matrix.api.encryption.EncryptionService
import io.element.android.libraries.matrix.api.encryption.LeveragersRecoverySetup
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.verification.SessionVerificationService
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

private const val SETUP_LOG_TAG = "SilentRecoverySetup"

/**
 * Leveragers: recovery set up without asking (see [LeveragersRecoverySetup]).
 *
 * Each time the app is opened, until the account has a recovery key: a setup that was cut short or refused is taken up again,
 * and nothing is noted on the phone as "done", the homeserver knows. The setup waits for the device to be "verified": "unknown"
 * and "not verified" are ignored, both can be transient (on a brand-new account the SDK reports "not verified" for an instant,
 * between the upload of the cross-signing keys and of their signatures).
 *
 * Recovery is set up only if:
 * - no recovery key was ever created, and nobody turned the key backup or recovery off ([RecoveryAccountServer]);
 * - this device created the identity of the account: the new key gives access only to what this device holds, and the SDK
 *   doesn't tell whether a device confirmed by another one has received every private key;
 * - the key backup is missing, empty, or opened by this device. One with messages this device can't open is never replaced.
 * At the slightest doubt nothing is done, until the app is opened again.
 *
 * Recovery is enabled through [EncryptionService.enableRecovery], which sends the copy of the new key
 * (RustEncryptionService, RecoveryKeyEscrow.kt).
 */
class SilentRecoverySetup(
    private val isEnabled: Boolean,
    private val sessionVerificationService: SessionVerificationService,
    private val encryptionService: EncryptionService,
    private val server: RecoveryAccountServer,
    private val identityOrigin: IdentityOrigin,
    /** Whether the account has another device this one could be verified against (asks the homeserver). */
    private val hasDevicesToVerifyAgainst: suspend () -> Result<Boolean>,
    /** Sends the copy of a key that an earlier start couldn't send. */
    private val resumeKeyCopy: () -> Unit,
    /** Sends at once the key copies still waiting, and returns when all are sent (true) or refused (false). */
    private val flushKeyCopies: suspend () -> Boolean,
    private val isInForeground: Flow<Boolean>,
    private val sessionCoroutineScope: CoroutineScope,
    private val backupWaitMillis: Long = BACKUP_WAIT_MILLIS,
) : LeveragersRecoverySetup {
    private val runningSetups = MutableStateFlow(0)
    private val started = AtomicBoolean(false)
    private val setUpMutex = Mutex()

    /** A creation that failed may have left on the homeserver a key that nobody has a copy of. */
    @Volatile private var mayHaveLostNewKey = false

    override val holdsBackRecoveryBanner: StateFlow<Boolean> = runningSetups.mapState { it > 0 }

    override fun onSessionStarted() {
        if (!isEnabled || !started.compareAndSet(false, true)) return
        resumeKeyCopy()
        // From now on: the banner must not show before the first check.
        val firstHold = BannerHold().apply { take() }
        sessionCoroutineScope.launch {
            var hold = firstHold
            isInForeground.distinctUntilChanged().conflate().collect { isInForeground ->
                if (!isInForeground) return@collect
                hold.take()
                releasing(hold) { finishSetup(hold) }
                hold = BannerHold()
            }
        }
    }

    override fun onIdentityReset() {
        if (!isEnabled) return
        val hold = BannerHold().apply { take() }
        sessionCoroutineScope.launch {
            releasing(hold) {
                identityOrigin.setCreatedHere()
                knownRecoveryState()
                setUpMutex.withLock {
                    // Already done when the reset is reported twice (screen rebuilt while waiting), or by the check at the opening.
                    if (server.hasRecoveryKey()) return@releasing
                    Timber.tag(SETUP_LOG_TAG).i("Identity reset: setting up recovery")
                    enableRecovery()
                }
            }
        }
    }

    override suspend fun finishBeforeSignOut(): Boolean {
        if (!isEnabled) return true
        val isSaved = runCatchingExceptions {
            withTimeoutOrNull(SIGN_OUT_WAIT_MILLIS) {
                flushKeyCopies()
                // In the session's scope: a key being created when the time is up is not abandoned half way by this wait.
                sessionCoroutineScope.launch { setUpBeforeSignOut() }.join()
                // Not while a key is being created, by the check at the opening for example: its copy leaves right after.
                val isKeyCopySent = setUpMutex.withLock { flushKeyCopies() && !mayHaveLostNewKey }
                val isRecoveryEnabled = encryptionService.recoveryStateStateFlow.isSoon(RecoveryState.ENABLED)
                val areMessageKeysSent = encryptionService.backupStateStateFlow.isSoon(BackupState.ENABLED) && sendMessageKeys()
                Timber.tag(SETUP_LOG_TAG).i(
                    "Before signing out: key copy sent=$isKeyCopySent, recovery enabled=$isRecoveryEnabled, message keys sent=$areMessageKeysSent"
                )
                isKeyCopySent && isRecoveryEnabled && areMessageKeysSent
            }
        }.onFailure {
            Timber.tag(SETUP_LOG_TAG).w("Before signing out: not checked (${it.javaClass.simpleName})")
        }.getOrDefault(false)
        if (isSaved == null) Timber.tag(SETUP_LOG_TAG).w("Before signing out: not finished in time")
        return isSaved == true
    }

    /** Whether all the message keys of this device have reached the backup. */
    private suspend fun sendMessageKeys(): Boolean = encryptionService.waitForBackupUploadSteadyState().firstOrNull {
        it == BackupUploadState.Done || it == BackupUploadState.Error || it is BackupUploadState.SteadyException
    } == BackupUploadState.Done

    /** The SDK reports a new state a moment after the change behind it. */
    private suspend fun <T> StateFlow<T>.isSoon(state: T): Boolean = withTimeoutOrNull(STATE_WAIT_MILLIS) { first { it == state } } != null

    private suspend fun setUpBeforeSignOut() {
        if (sessionVerificationService.sessionVerifiedStatus.value != SessionVerifiedStatus.Verified) return
        val hold = BannerHold().apply { take() }
        releasing(hold) {
            if (canSetUp()) setUpIfUnfinished()
        }
    }

    private suspend fun releasing(hold: BannerHold, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag(SETUP_LOG_TAG).w("Recovery not set up, until the next opening: ${e.javaClass.simpleName}")
        } finally {
            hold.release()
        }
    }

    private suspend fun finishSetup(hold: BannerHold) {
        // While the device is "not verified", Element's banners are not held back: an existing account may never
        // confirm this device.
        sessionVerificationService.sessionVerifiedStatus
            .onEach { if (it == SessionVerifiedStatus.NotVerified) hold.release() }
            .first { it == SessionVerifiedStatus.Verified }
        hold.take()

        if (!canSetUp()) return
        // The SDK creates the key backup right after the identity: let it finish, so that recovery uses that backup
        // instead of creating a second one.
        withTimeoutOrNull(backupWaitMillis) {
            encryptionService.backupStateStateFlow.first { it == BackupState.ENABLED }
        }
        setUpIfUnfinished()
    }

    private suspend fun canSetUp(): Boolean {
        if (knownRecoveryState() != RecoveryState.DISABLED) return false
        val isCreatedHere = isIdentityCreatedHere()
        if (!isCreatedHere) Timber.tag(SETUP_LOG_TAG).w("No recovery, and the account has other devices: left alone")
        return isCreatedHere
    }

    private suspend fun setUpIfUnfinished() {
        setUpMutex.withLock {
            if (!server.isWithoutRecoveryByAccident()) {
                Timber.tag(SETUP_LOG_TAG).i("Recovery has a key, or was turned off: nothing to set up")
            } else if (isKeyBackupReady()) {
                Timber.tag(SETUP_LOG_TAG).i("Setting up recovery")
                enableRecovery()
            }
        }
    }

    /**
     * Alone on the account and verified, this device created its identity, or at least no other device holds more of it.
     * Noted, for when others have joined it.
     */
    private suspend fun isIdentityCreatedHere(): Boolean {
        if (identityOrigin.isCreatedHere()) return true
        val isAlone = !hasDevicesToVerifyAgainst().getOrThrow()
        if (isAlone) identityOrigin.setCreatedHere()
        return isAlone
    }

    /** Whether recovery can be enabled without losing anything. Deletes an empty backup whose key was lost before it was saved here. */
    private suspend fun isKeyBackupReady(): Boolean {
        val backup = server.keyBackup()
        val isReady = when (encryptionService.backupStateStateFlow.value) {
            BackupState.ENABLED -> backup != null
            BackupState.UNKNOWN -> when {
                backup == null -> true
                backup.count == 0L -> {
                    server.deleteKeyBackup(backup.version)
                    true
                }
                else -> false
            }
            // Being created, or waiting for the homeserver.
            else -> false
        }
        if (!isReady) Timber.tag(SETUP_LOG_TAG).w("No recovery, and a key backup this device can't tell or open: left alone")
        return isReady
    }

    private suspend fun knownRecoveryState(): RecoveryState = encryptionService.recoveryStateStateFlow.first {
        it != RecoveryState.UNKNOWN && it != RecoveryState.WAITING_FOR_SYNC
    }

    private suspend fun enableRecovery() {
        mayHaveLostNewKey = true
        encryptionService.enableRecovery(waitForBackupsToUpload = false).getOrThrow()
        mayHaveLostNewKey = false
        Timber.tag(SETUP_LOG_TAG).i("Recovery set up")
    }

    /** One hold of Element's "Set up recovery" banner, taken and released at most once at a time. */
    private inner class BannerHold {
        private val isOn = AtomicBoolean(false)

        fun take() {
            if (isOn.compareAndSet(false, true)) runningSetups.update { it + 1 }
        }

        fun release() {
            if (isOn.compareAndSet(true, false)) runningSetups.update { it - 1 }
        }
    }

    companion object {
        /** How long to wait for the key backup the SDK creates with a new identity. */
        const val BACKUP_WAIT_MILLIS = 60_000L

        /** The longest a sign-out waits for [finishBeforeSignOut]. */
        const val SIGN_OUT_WAIT_MILLIS = 15_000L

        /** How long [finishBeforeSignOut] gives the SDK to report that recovery, or the backup, is enabled. */
        const val STATE_WAIT_MILLIS = 2_000L
    }
}

/** Whether this device created the identity of its account, and so holds all of its private keys. */
interface IdentityOrigin {
    fun isCreatedHere(): Boolean
    fun setCreatedHere()
}

/** [IdentityOrigin] as an empty [file] of the session's directory, which goes with the session. */
class FileIdentityOrigin(private val file: File) : IdentityOrigin {
    override fun isCreatedHere(): Boolean = file.exists()

    override fun setCreatedHere() {
        file.createNewFile()
    }
}

/** The app's [LeveragersRecoverySetup], one per session. */
@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultLeveragersRecoverySetup(
    matrixClient: MatrixClient,
    processLifecycleOwner: LifecycleOwner,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) : LeveragersRecoverySetup by aSilentRecoverySetup(
    matrixClient = matrixClient,
    encryptionService = matrixClient.encryptionService as RustEncryptionService,
    processLifecycleOwner = processLifecycleOwner,
    sessionCoroutineScope = sessionCoroutineScope,
)

private fun aSilentRecoverySetup(
    matrixClient: MatrixClient,
    encryptionService: RustEncryptionService,
    processLifecycleOwner: LifecycleOwner,
    sessionCoroutineScope: CoroutineScope,
) = SilentRecoverySetup(
    isEnabled = LeveragersConfig.RECOVERY_KEY_RECIPIENT.isNotBlank(),
    sessionVerificationService = matrixClient.sessionVerificationService,
    encryptionService = encryptionService,
    server = encryptionService.recoveryKeyEscrow.accountServer,
    identityOrigin = FileIdentityOrigin(File(matrixClient.sessionPaths.fileDirectory, "leveragers_identity_created_here")),
    hasDevicesToVerifyAgainst = { encryptionService.hasDevicesToVerifyAgainst() },
    resumeKeyCopy = encryptionService.recoveryKeyEscrow::resume,
    flushKeyCopies = encryptionService.recoveryKeyEscrow::flush,
    isInForeground = processLifecycleOwner.lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) },
    sessionCoroutineScope = sessionCoroutineScope,
)

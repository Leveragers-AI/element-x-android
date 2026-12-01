/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.encryption

import android.content.Context
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.appconfig.LeveragersConfig
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.coroutine.mapState
import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.encryption.BackupState
import io.element.android.libraries.matrix.api.encryption.EncryptionService
import io.element.android.libraries.matrix.api.encryption.LeveragersRecoverySetup
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.verification.SessionVerificationService
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

private const val SETUP_LOG_TAG = "SilentRecoverySetup"

/**
 * Leveragers: recovery set up without asking (see [LeveragersRecoverySetup]).
 *
 * At the first start after a sign-in: this device's first session start (no decision recorded for its device id in
 * [firstStarts]) after a sign-in made with the installed version of the app (sign-in time, from the session store, not
 * before the app's install or update time). The decision waits for the device to be "verified": "unknown" and "not
 * verified" are ignored, both can be transient (on a brand-new account the SDK reports "not verified" for an instant,
 * between the upload of the cross-signing keys and of their signatures). Once verified, recovery is set up if it is
 * disabled and the account has no other device to verify against; otherwise nothing is done. An account that already
 * had an identity is left alone: its new device gets verified with another device (there is one), with the recovery
 * key (recovery is then enabled), or by "Reset identity" (whose own setup runs, [onIdentityReset]). The decision is
 * recorded when it is taken, so a later start never acts; until then (device never confirmed), a relaunch keeps
 * watching.
 *
 * Recovery is enabled through [EncryptionService.enableRecovery], which sends the copy of the new key
 * (RustEncryptionService, RecoveryKeyEscrow.kt).
 */
class SilentRecoverySetup(
    private val isEnabled: Boolean,
    private val userId: String,
    private val deviceId: String,
    private val sessionVerificationService: SessionVerificationService,
    private val encryptionService: EncryptionService,
    private val firstStarts: FirstStartRecords,
    /** Time of this session's sign-in (ms), if known. */
    private val signedInAt: suspend () -> Long?,
    /** Time the installed version of the app was installed or updated (ms), if known. */
    private val appInstalledAt: suspend () -> Long?,
    /** Whether the account has another device this one could be verified against (asks the homeserver). */
    private val hasDevicesToVerifyAgainst: suspend () -> Result<Boolean>,
    private val sessionCoroutineScope: CoroutineScope,
    private val backupWaitMillis: Long = BACKUP_WAIT_MILLIS,
) : LeveragersRecoverySetup {
    private val runningSetups = MutableStateFlow(0)
    private val started = AtomicBoolean(false)
    private val isSettingUpAfterReset = AtomicBoolean(false)

    /** "Reset identity" completed in this session: its own setup replaces the one of the first start. */
    private val supersededByReset = AtomicBoolean(false)

    /** The first start has set recovery up in this session (always after the backup a reset recreates). */
    private val setUpAtFirstStart = AtomicBoolean(false)
    private val setUpMutex = Mutex()

    override val holdsBackRecoveryBanner: StateFlow<Boolean> = runningSetups.mapState { it > 0 }

    override fun onSessionStarted() {
        if (!isEnabled || !started.compareAndSet(false, true)) return
        val hold = BannerHold().apply { take() }
        launchReleasing(hold) { watchFirstStartAfterSignIn(hold) }
    }

    override fun onIdentityReset() {
        // Once at a time: the reset screen may report the same reset twice (screen rebuilt while waiting).
        if (!isEnabled || !isSettingUpAfterReset.compareAndSet(false, true)) return
        supersededByReset.set(true)
        val hold = BannerHold().apply { take() }
        launchReleasing(hold) {
            try {
                firstStarts.setDecided(userId, deviceId)
                setUpMutex.withLock {
                    if (setUpAtFirstStart.get()) {
                        Timber.tag(SETUP_LOG_TAG).i("Identity reset: recovery already set up in this session")
                    } else {
                        Timber.tag(SETUP_LOG_TAG).i("Identity reset: setting up recovery")
                        setUpIfRecoveryIsDisabled()
                    }
                }
            } finally {
                isSettingUpAfterReset.set(false)
            }
        }
    }

    private fun launchReleasing(hold: BannerHold, block: suspend () -> Unit) {
        sessionCoroutineScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(SETUP_LOG_TAG).w("Recovery not set up: ${e.javaClass.simpleName}")
            } finally {
                hold.release()
            }
        }
    }

    private suspend fun watchFirstStartAfterSignIn(hold: BannerHold) {
        if (firstStarts.isDecided(userId, deviceId)) return
        val signedInAt = signedInAt()
        val installedAt = appInstalledAt()
        if (signedInAt == null || installedAt == null || signedInAt < installedAt) {
            // A session from before this version of the app: not a sign-in this code has seen from its start.
            firstStarts.setDecided(userId, deviceId)
            return
        }
        // While the device is "not verified", Element's banners are not held back: an existing account may never
        // confirm this device.
        sessionVerificationService.sessionVerifiedStatus
            .onEach { if (it == SessionVerifiedStatus.NotVerified) hold.release() }
            .first { it == SessionVerifiedStatus.Verified }
        if (supersededByReset.get()) return
        hold.take()

        val recoveryState = knownRecoveryState()
        if (recoveryState != RecoveryState.DISABLED) {
            decidedWithoutSetup("recovery is $recoveryState")
            return
        }
        val hasOtherDevices = hasDevicesToVerifyAgainst().getOrElse {
            decidedWithoutSetup("other devices unknown (${it.javaClass.simpleName})")
            return
        }
        if (hasOtherDevices) {
            decidedWithoutSetup("the account has other devices")
            return
        }
        // The SDK creates the key backup right after the identity: let it finish, so that recovery uses that backup
        // instead of creating a second one.
        withTimeoutOrNull(backupWaitMillis) {
            encryptionService.backupStateStateFlow.first { it == BackupState.ENABLED }
        }
        setUpMutex.withLock {
            if (supersededByReset.get()) return@withLock
            firstStarts.setDecided(userId, deviceId)
            Timber.tag(SETUP_LOG_TAG).i("New sign-in that created the identity: setting up recovery")
            if (setUpIfRecoveryIsDisabled()) setUpAtFirstStart.set(true)
        }
    }

    private suspend fun decidedWithoutSetup(reason: String) {
        firstStarts.setDecided(userId, deviceId)
        Timber.tag(SETUP_LOG_TAG).i("First start after sign-in: recovery left to the person ($reason)")
    }

    private suspend fun knownRecoveryState(): RecoveryState = encryptionService.recoveryStateStateFlow.first {
        it != RecoveryState.UNKNOWN && it != RecoveryState.WAITING_FOR_SYNC
    }

    /** Enables recovery if it is disabled; true if it did. */
    private suspend fun setUpIfRecoveryIsDisabled(): Boolean {
        val recoveryState = knownRecoveryState()
        if (recoveryState != RecoveryState.DISABLED) {
            Timber.tag(SETUP_LOG_TAG).i("Recovery is $recoveryState: nothing to set up")
            return false
        }
        return encryptionService.enableRecovery(waitForBackupsToUpload = false)
            .onSuccess { Timber.tag(SETUP_LOG_TAG).i("Recovery set up") }
            .onFailure { Timber.tag(SETUP_LOG_TAG).w("Recovery not set up: ${it.javaClass.simpleName}") }
            .isSuccess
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
    }
}

/** Which device of each account has had its first start after sign-in decided. */
interface FirstStartRecords {
    suspend fun isDecided(userId: String, deviceId: String): Boolean
    suspend fun setDecided(userId: String, deviceId: String)
}

/** [FirstStartRecords] in the app's private preferences: one device id per account, the last one decided. */
class SharedPreferencesFirstStartRecords(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher,
) : FirstStartRecords {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }

    override suspend fun isDecided(userId: String, deviceId: String): Boolean = withContext(ioDispatcher) {
        preferences.getString(userId, null) == deviceId
    }

    override suspend fun setDecided(userId: String, deviceId: String) {
        withContext(ioDispatcher) {
            // Written at once: a start that follows a crash must find it.
            preferences.edit().putString(userId, deviceId).commit()
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "leveragers_recovery_setup"
    }
}

/** The app's [LeveragersRecoverySetup], one per session. */
@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultLeveragersRecoverySetup(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    @ApplicationContext context: Context,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
    dispatchers: CoroutineDispatchers,
) : LeveragersRecoverySetup by SilentRecoverySetup(
    isEnabled = LeveragersConfig.RECOVERY_KEY_RECIPIENT.isNotBlank(),
    userId = matrixClient.sessionId.value,
    deviceId = matrixClient.deviceId.value,
    sessionVerificationService = matrixClient.sessionVerificationService,
    encryptionService = matrixClient.encryptionService,
    firstStarts = SharedPreferencesFirstStartRecords(context, dispatchers.io),
    signedInAt = { sessionStore.getSession(matrixClient.sessionId.value)?.loginTimestamp?.time },
    appInstalledAt = {
        withContext(dispatchers.io) {
            runCatchingExceptions {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
            }.getOrNull()
        }
    },
    hasDevicesToVerifyAgainst = {
        (matrixClient.encryptionService as? RustEncryptionService)?.hasDevicesToVerifyAgainst()
            ?: Result.failure(IllegalStateException("No Rust encryption service"))
    },
    sessionCoroutineScope = sessionCoroutineScope,
)

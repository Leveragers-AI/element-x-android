/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.encryption

import kotlinx.coroutines.flow.StateFlow

/**
 * Leveragers: sets up recovery without asking, as our Element Web does, after a sign-in that created the account's
 * encryption identity, and after "Reset identity". A setup that was cut short is taken up again each time the app is
 * opened. The new recovery key reaches Leveragers like any key the app creates (RecoveryKeyEscrow.kt).
 * Does nothing when LeveragersConfig.RECOVERY_KEY_RECIPIENT is empty.
 */
interface LeveragersRecoverySetup {
    /** True while recovery is being set up, or may be: Element's "Set up recovery" banner waits meanwhile. */
    val holdsBackRecoveryBanner: StateFlow<Boolean>

    /** To call once when the session starts, before its first verification state is known. */
    fun onSessionStarted()

    /** To call when "Reset identity" has completed. */
    fun onIdentityReset()

    /**
     * To call before the user signs out: finishes the setup, sends the key copies still waiting and lets the message keys
     * reach the backup. Returns after 15 seconds at most, and never throws.
     *
     * @return false unless all of it is known to be saved: the user must then be warned before signing out.
     */
    suspend fun finishBeforeSignOut(): Boolean
}

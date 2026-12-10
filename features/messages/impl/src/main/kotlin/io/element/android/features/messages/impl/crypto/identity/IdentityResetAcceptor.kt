/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.crypto.identity

import io.element.android.appconfig.LeveragersConfig
import io.element.android.libraries.matrix.api.encryption.EncryptionService
import io.element.android.libraries.matrix.api.encryption.identity.IdentityState
import io.element.android.libraries.matrix.ui.room.RoomMemberIdentityStateChange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import timber.log.Timber

/**
 * Leveragers: accepts (pins) the new identity of the members who reset it, as the button of the banner does, and returns
 * the changes that still need the banner: a verified member whose identity changed, or a reset that couldn't be accepted
 * (tried again at the next change). See [LeveragersConfig.ACCEPTS_IDENTITY_RESETS].
 */
internal suspend fun ImmutableList<RoomMemberIdentityStateChange>.acceptingIdentityResets(
    encryptionService: EncryptionService,
): ImmutableList<RoomMemberIdentityStateChange> {
    if (!LeveragersConfig.ACCEPTS_IDENTITY_RESETS) return this
    return filterNot { change ->
        change.identityState == IdentityState.PinViolation &&
            encryptionService.pinUserIdentity(change.identityRoomMember.userId)
                .onFailure { Timber.e(it, "Failed to accept the reset identity of ${change.identityRoomMember.userId}, showing the banner") }
                .isSuccess
    }.toImmutableList()
}

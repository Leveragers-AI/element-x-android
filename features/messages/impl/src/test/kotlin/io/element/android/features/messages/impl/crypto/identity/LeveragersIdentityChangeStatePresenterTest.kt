/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.crypto.identity

import com.google.common.truth.Truth.assertThat
import io.element.android.appconfig.LeveragersConfig
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.encryption.identity.IdentityState
import io.element.android.libraries.matrix.api.encryption.identity.IdentityStateChange
import io.element.android.libraries.matrix.test.A_USER_ID_2
import io.element.android.libraries.matrix.test.A_USER_ID_3
import io.element.android.libraries.matrix.test.encryption.FakeEncryptionService
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class LeveragersIdentityChangeStatePresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    @Before
    fun setUp() {
        assumeTrue(LeveragersConfig.ACCEPTS_IDENTITY_RESETS)
    }

    @Test
    fun `a reset identity is accepted without a banner`() = runTest {
        val pinUserIdentity = lambdaRecorder<UserId, Result<Unit>> { Result.success(Unit) }
        val identityStateChanges = MutableStateFlow(emptyList<IdentityStateChange>())
        val presenter = createPresenter(identityStateChanges, FakeEncryptionService(pinUserIdentityResult = pinUserIdentity))
        presenter.test {
            assertThat(awaitItem().roomMemberIdentityStateChanges).isEmpty()
            identityStateChanges.emit(listOf(IdentityStateChange(A_USER_ID_2, IdentityState.PinViolation)))
            expectNoEvents()
            pinUserIdentity.assertions().isCalledOnce().with(value(A_USER_ID_2))
        }
    }

    @Test
    fun `a verified member whose identity changed still shows the banner`() = runTest {
        val pinUserIdentity = lambdaRecorder<UserId, Result<Unit>> { Result.success(Unit) }
        val identityStateChanges = MutableStateFlow(emptyList<IdentityStateChange>())
        val presenter = createPresenter(identityStateChanges, FakeEncryptionService(pinUserIdentityResult = pinUserIdentity))
        presenter.test {
            assertThat(awaitItem().roomMemberIdentityStateChanges).isEmpty()
            identityStateChanges.emit(
                listOf(
                    IdentityStateChange(A_USER_ID_2, IdentityState.VerificationViolation),
                    IdentityStateChange(A_USER_ID_3, IdentityState.PinViolation),
                )
            )
            val changes = awaitItem().roomMemberIdentityStateChanges
            assertThat(changes.map { it.identityRoomMember.userId to it.identityState })
                .containsExactly(A_USER_ID_2 to IdentityState.VerificationViolation)
            pinUserIdentity.assertions().isCalledOnce().with(value(A_USER_ID_3))
        }
    }

    @Test
    fun `the banner shows when the reset identity can't be accepted`() = runTest {
        val pinUserIdentity = lambdaRecorder<UserId, Result<Unit>> { Result.failure(IllegalStateException("No identity")) }
        val identityStateChanges = MutableStateFlow(emptyList<IdentityStateChange>())
        val presenter = createPresenter(identityStateChanges, FakeEncryptionService(pinUserIdentityResult = pinUserIdentity))
        presenter.test {
            assertThat(awaitItem().roomMemberIdentityStateChanges).isEmpty()
            identityStateChanges.emit(listOf(IdentityStateChange(A_USER_ID_2, IdentityState.PinViolation)))
            val changes = awaitItem().roomMemberIdentityStateChanges
            assertThat(changes.map { it.identityRoomMember.userId to it.identityState })
                .containsExactly(A_USER_ID_2 to IdentityState.PinViolation)
            pinUserIdentity.assertions().isCalledOnce().with(value(A_USER_ID_2))
        }
    }

    private fun createPresenter(
        identityStateChanges: MutableStateFlow<List<IdentityStateChange>>,
        encryptionService: FakeEncryptionService,
    ) = IdentityChangeStatePresenter(
        room = FakeJoinedRoom(identityStateChangesFlow = identityStateChanges).apply {
            givenRoomInfo(aRoomInfo(isEncrypted = true))
        },
        encryptionService = encryptionService,
    )
}

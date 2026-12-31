/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.draft

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.test.A_MESSAGE
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MatrixComposerDraftStoreTest {
    @Test
    fun `reading the draft leaves it stored`() = runTest {
        var stored: ComposerDraft? = ComposerDraft(A_MESSAGE, null, ComposerDraftType.NewMessage)
        val client = FakeMatrixClient().apply {
            givenGetRoomResult(
                A_ROOM_ID,
                FakeBaseRoom(
                    loadComposerDraftLambda = { Result.success(stored) },
                    clearComposerDraftLambda = {
                        stored = null
                        Result.success(Unit)
                    },
                ),
            )
        }
        val sut = MatrixComposerDraftStore(client)

        val loaded = sut.loadDraft(A_ROOM_ID, threadRoot = null)

        assertThat(loaded?.plainText).isEqualTo(A_MESSAGE)
        assertThat(stored).isEqualTo(loaded)

        sut.updateDraft(A_ROOM_ID, threadRoot = null, draft = null)
        assertThat(stored).isNull()
    }
}

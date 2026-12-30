/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.draft.FakeComposerDraftService
import io.element.android.features.messages.impl.messagecomposer.anEditMode
import io.element.android.features.messages.test.FakeMessageComposerContext
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.libraries.matrix.test.room.FakeJoinedRoom
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import kotlinx.coroutines.test.runTest
import org.junit.Test

class UnsentCaptionTest {
    private data class Place(val threadRoot: ThreadId?, val isVolatile: Boolean)

    private val drafts = mutableMapOf<Place, ComposerDraft?>()

    @Test
    fun `the caption becomes the draft of an empty composer`() = runTest {
        createUnsentCaption().giveBack("caption", threadRoot = null)

        assertThat(drafts).containsExactly(Place(null, false), ComposerDraft("caption", null, ComposerDraftType.NewMessage))
    }

    @Test
    fun `the caption goes above what is written, which stays a reply`() = runTest {
        drafts[Place(null, false)] = ComposerDraft("**written**", "<strong>written</strong>", ComposerDraftType.Reply(AN_EVENT_ID))

        createUnsentCaption().giveBack("caption", threadRoot = null)

        assertThat(drafts[Place(null, false)]).isEqualTo(ComposerDraft("caption\n**written**", null, ComposerDraftType.Reply(AN_EVENT_ID)))
    }

    @Test
    fun `the caption goes to the thread it was typed in`() = runTest {
        createUnsentCaption().giveBack("caption", threadRoot = A_THREAD_ID)

        assertThat(drafts.keys).containsExactly(Place(A_THREAD_ID, false))
    }

    @Test
    fun `the caption is not added to a message being edited`() = runTest {
        val edit = ComposerDraft("edited", null, ComposerDraftType.Edit(AN_EVENT_ID))
        drafts[Place(null, false)] = edit
        drafts[Place(null, true)] = ComposerDraft("before", null, ComposerDraftType.NewMessage)

        createUnsentCaption(anEditMode()).giveBack("caption", threadRoot = null)

        assertThat(drafts[Place(null, false)]).isEqualTo(edit)
        assertThat(drafts[Place(null, true)]?.plainText).isEqualTo("caption\nbefore")
    }

    @Test
    fun `without a caption, the draft is left alone`() = runTest {
        createUnsentCaption().giveBack(" ", threadRoot = null)

        assertThat(drafts).isEmpty()
    }

    private fun createUnsentCaption(composerMode: MessageComposerMode = MessageComposerMode.Normal) = UnsentCaption(
        room = FakeJoinedRoom(),
        draftService = FakeComposerDraftService().apply {
            loadDraftLambda = { _, threadRoot, isVolatile -> drafts[Place(threadRoot, isVolatile)] }
            saveDraftLambda = { _, threadRoot, draft, isVolatile -> drafts[Place(threadRoot, isVolatile)] = draft }
        },
        messageComposerContext = FakeMessageComposerContext(composerMode),
    )
}

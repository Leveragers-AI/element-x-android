/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import dev.zacsweers.metro.Inject
import io.element.android.features.messages.api.MessageComposerContext
import io.element.android.features.messages.impl.draft.ComposerDraftService
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.draft.ComposerDraft
import io.element.android.libraries.matrix.api.room.draft.ComposerDraftType

/**
 * Leveragers: the text typed with a file which is not sent goes back to the composer of its conversation, through the
 * draft that the composer reads when it is back on screen.
 */
@Inject
class UnsentCaption(
    private val room: JoinedRoom,
    private val draftService: ComposerDraftService,
    private val messageComposerContext: MessageComposerContext,
) {
    /** Puts [caption] above what is already written in the room, or in the thread [threadRoot]. */
    suspend fun giveBack(caption: String, threadRoot: ThreadId?) {
        if (caption.isBlank()) return
        // During an edit, the composer holds a message already sent: the caption waits with what was written before.
        val isVolatile = messageComposerContext.composerMode.isEditing
        val draft = draftService.loadDraft(room.roomId, threadRoot, isVolatile)
        val newDraft = if (draft == null) {
            ComposerDraft(plainText = caption, htmlText = null, draftType = ComposerDraftType.NewMessage)
        } else {
            // The caption is in Markdown, so is the plain text of a formatted draft.
            draft.copy(plainText = "$caption\n${draft.plainText}", htmlText = null)
        }
        draftService.updateDraft(room.roomId, threadRoot, newDraft, isVolatile)
    }
}

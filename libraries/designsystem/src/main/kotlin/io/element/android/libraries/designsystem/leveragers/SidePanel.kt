/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.leveragers

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect

/** How far a drag has to go, in dp, to open or close the panel. */
private const val DRAG_THRESHOLD = 120f

/** How long a drag goes on at its last speed, in seconds. */
private const val DRAG_PROJECTION = 0.2f

/**
 * Leveragers: the room list as a panel under the conversation, which slides aside like a card. Without a conversation there is no panel:
 * the room list is the screen.
 */
@Stable
class SidePanel {
    /** Whether the rooms are shown beside the conversation. */
    var isOpen by mutableStateOf(false)
        private set

    /** How far the finger moved the conversation, in dp towards the end, or null when nothing is dragged. */
    var dragTranslation by mutableStateOf<Float?>(null)
        private set

    /** Whether another room than the displayed one has something new. */
    var showsUnreadDot by mutableStateOf(false)

    /** The id of the room of the conversation, if any. */
    var currentRoomId by mutableStateOf<String?>(null)

    /** Where a swipe opens the panel, in the coordinates of the window: the messages. */
    var swipeArea: Rect? = null

    /** Waited for before the conversation is replaced by the one of a room chosen in the panel: its room can't be read afterwards. */
    var onLeaveConversation: (suspend () -> Unit)? = null

    fun open() {
        dragTranslation = null
        isOpen = true
    }

    fun close() {
        dragTranslation = null
        isOpen = false
    }

    fun drag(translation: Float) {
        dragTranslation = translation
    }

    /** Settles where the drag would have gone at its last speed, in dp per second. */
    fun endDrag(velocity: Float) {
        val translation = dragTranslation ?: return
        val predictedTranslation = translation + velocity * DRAG_PROJECTION
        if (if (isOpen) predictedTranslation >= -DRAG_THRESHOLD else predictedTranslation > DRAG_THRESHOLD) open() else close()
    }

    fun cancelDrag() {
        dragTranslation = null
    }
}

/** The panel that the current screen is in, or can open instead of going back. Null on large screens. */
val LocalSidePanel = staticCompositionLocalOf<SidePanel?> { null }

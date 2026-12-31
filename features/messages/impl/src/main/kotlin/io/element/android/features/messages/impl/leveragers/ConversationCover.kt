/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.BackStackElements
import io.element.android.features.messages.impl.MessagesFlowNode.NavTarget
import io.element.android.libraries.architecture.overlay.Overlay
import io.element.android.libraries.designsystem.leveragers.LocalSidePanel

private val LocalIsUnderOverlay = compositionLocalOf { false }

/** Leveragers: whether the conversation, though still composed, is hidden by a full screen media or by the side panel: nothing in it is read. */
@Composable
internal fun isConversationCovered(): Boolean = LocalIsUnderOverlay.current || LocalSidePanel.current?.isOpen == true

/**
 * Leveragers: tells the [content] when the conversation is covered, see [isConversationCovered].
 * [onHiddenChange] is called with whether the conversation is hidden, by a cover or by another screen of the room.
 */
@Composable
internal fun ConversationCover(
    overlay: Overlay<NavTarget>,
    backstack: BackStack<NavTarget>,
    onHiddenChange: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val overlayElements by overlay.elements.collectAsState()
    val backstackElements by backstack.elements.collectAsState()
    val isUnderOverlay = overlayElements.activeNavTarget() != null
    val isConversationActive = when (backstackElements.activeNavTarget()) {
        is NavTarget.Messages,
        is NavTarget.Thread -> true
        else -> false
    }
    val isHidden = isUnderOverlay || !isConversationActive || isConversationCovered()
    val latestOnHiddenChange by rememberUpdatedState(onHiddenChange)
    LaunchedEffect(isHidden) { latestOnHiddenChange(isHidden) }
    CompositionLocalProvider(LocalIsUnderOverlay provides isUnderOverlay, content = content)
}

private fun BackStackElements<NavTarget>.activeNavTarget(): NavTarget? =
    lastOrNull { it.targetState == BackStack.State.ACTIVE }?.key?.navTarget

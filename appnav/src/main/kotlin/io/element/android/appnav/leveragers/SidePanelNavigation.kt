/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.leveragers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import com.bumble.appyx.core.navigation.NavKey
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.BackStackElements
import io.element.android.appconfig.LeveragersConfig
import io.element.android.appnav.LoggedInFlowNode
import io.element.android.appnav.LoggedInFlowNode.NavTarget
import io.element.android.appnav.rememberLoggedInFlowTransitionHandler
import io.element.android.libraries.architecture.appyx.SafeChildren
import io.element.android.libraries.designsystem.leveragers.LocalSidePanel
import io.element.android.libraries.designsystem.leveragers.SIDE_PANEL_MAX_SCREEN_WIDTH
import io.element.android.libraries.designsystem.leveragers.SidePanel
import io.element.android.libraries.designsystem.leveragers.SidePanelLayout
import io.element.android.libraries.matrix.api.core.RoomIdOrAlias
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Leveragers: tablets keep Element's navigation. */
@Composable
internal fun hasSidePanel(): Boolean {
    return LeveragersConfig.HAS_ROOM_LIST_PANEL && LocalConfiguration.current.smallestScreenWidthDp.dp < SIDE_PANEL_MAX_SCREEN_WIDTH
}

/**
 * Leveragers: the screens of the backstack, with the room list under the conversation instead of behind it.
 */
@Composable
internal fun LoggedInFlowNode.SidePanelBackstackView(sidePanel: SidePanel) {
    val elements by backstack.elements.collectAsState()
    val screenState by backstack.screenState.collectAsState()
    val homeKey = elements.firstOrNull { it.key.navTarget == NavTarget.Home }?.key
    val isHomeOnScreen = screenState.onScreen.any { it.key == homeKey }
    val isRoomOnScreen = screenState.onScreen.any { it.key.navTarget is NavTarget.Room }
    val homeStateHolder = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalSidePanel provides sidePanel) {
        SidePanelLayout(
            sidePanel = sidePanel,
            isEnabled = isRoomOnScreen && !isHomeOnScreen,
        ) {
            val isHomeVisible = isHomeOnScreen || isRoomOnScreen && isPanelVisible
            if (homeKey != null && isHomeVisible) {
                Panel(isFullWidth = isHomeOnScreen) {
                    val homeNode = remember(homeKey.id) { childOrCreate(homeKey).node }
                    if (!isHomeOnScreen) {
                        KeepResumedInSidePanel(homeNode, homeKey)
                    }
                    homeStateHolder.SaveableStateProvider(homeKey) {
                        homeNode.Compose()
                    }
                }
            }
            SafeChildren(
                navModel = backstack,
                transitionHandler = rememberLoggedInFlowTransitionHandler(backstack, sidePanel),
            ) {
                children<NavTarget> { child, descriptor ->
                    when (descriptor.element) {
                        // Shown by the panel, but its transition has to last as long as the one of the other screen.
                        NavTarget.Home -> Box(Modifier.fillMaxSize().then(transitionModifier))
                        is NavTarget.Room -> Card { child() }
                        else -> child()
                    }
                }
            }
        }
    }
}

/** For the backstack, the room list isn't on screen: without this, its back handlers (search) wouldn't work. */
@Composable
private fun LoggedInFlowNode.KeepResumedInSidePanel(homeNode: Node, homeKey: NavKey<NavTarget>) {
    LaunchedEffect(homeNode) {
        try {
            combine(lifecycle.currentStateFlow, homeNode.lifecycle.currentStateFlow, ::Pair).collect { (state, homeState) ->
                if (homeState != state && homeState != Lifecycle.State.DESTROYED) {
                    homeNode.updateLifecycleState(state)
                }
            }
        } finally {
            val isStashed = backstack.screenState.value.offScreen.any { it.key == homeKey }
            if (isStashed && homeNode.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                homeNode.updateLifecycleState(Lifecycle.State.CREATED)
            }
        }
    }
}

/**
 * Closes the panel when a conversation is opened or left, and tells it what is new in the other rooms.
 */
internal suspend fun SidePanel.followConversation(
    elements: Flow<BackStackElements<NavTarget>>,
    roomSummaries: Flow<List<RoomSummary>>,
) = coroutineScope {
    val activeKey = elements
        .map { list -> list.lastOrNull { it.targetState == BackStack.State.ACTIVE }?.key }
        .distinctUntilChanged()
    launch {
        var conversationKey: NavKey<NavTarget>? = null
        activeKey.collect { key ->
            // Another screen over the conversation, such as the settings, changes nothing: the panel is still there when it's closed.
            val isConversation = key?.navTarget is NavTarget.Room
            if (key != conversationKey && (isConversation || key?.navTarget == NavTarget.Home)) {
                close()
                conversationKey = key.takeIf { isConversation }
                currentRoomId = (conversationKey?.room as? RoomIdOrAlias.Id)?.roomId?.value
            }
        }
    }
    launch {
        combine(activeKey.map { it?.room }, roomSummaries) { room, summaries -> summaries.hasNewsOutside(room) }
            .collect { showsUnreadDot = it }
    }
    Unit
}

private val NavKey<NavTarget>.room get() = (navTarget as? NavTarget.Room)?.roomIdOrAlias

/** Whether another room has something new. A muted one only counts when the user is mentioned, or marked it as unread. */
internal fun List<RoomSummary>.hasNewsOutside(room: RoomIdOrAlias?): Boolean = any { summary ->
    val info = summary.info
    val isDisplayed = when (room) {
        is RoomIdOrAlias.Id -> summary.roomId == room.roomId
        is RoomIdOrAlias.Alias -> info.canonicalAlias == room.roomAlias
        null -> false
    }
    !isDisplayed && (
        info.isMarkedUnread ||
            info.numUnreadMentions > 0 ||
            info.userDefinedNotificationMode != RoomNotificationMode.MUTE && info.numUnreadMessages > 0
        )
}

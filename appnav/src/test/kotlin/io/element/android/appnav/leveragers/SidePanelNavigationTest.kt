/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.leveragers

import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.operation.pop
import com.bumble.appyx.navmodel.backstack.operation.push
import com.google.common.truth.Truth.assertThat
import io.element.android.appnav.LoggedInFlowNode.NavTarget
import io.element.android.libraries.designsystem.leveragers.SidePanel
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.toRoomIdOrAlias
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomSummary
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SidePanelNavigationTest {
    private val sidePanel = SidePanel()
    private val backstack = BackStack<NavTarget>(initialElement = NavTarget.Home, savedStateMap = null)

    @Test
    fun `the panel closes when a conversation is opened or left, but not behind another screen`() = runTest(UnconfinedTestDispatcher()) {
        backgroundScope.launch { sidePanel.followConversation(backstack.elements, MutableStateFlow(emptyList())) }
        assertThat(sidePanel.currentRoomId).isNull()

        backstack.push(aRoom(A_ROOM_ID))
        assertThat(sidePanel.currentRoomId).isEqualTo(A_ROOM_ID.value)
        sidePanel.open()
        backstack.push(NavTarget.Settings())
        backstack.pop()
        assertThat(sidePanel.isOpen).isTrue()
        assertThat(sidePanel.currentRoomId).isEqualTo(A_ROOM_ID.value)

        backstack.push(aRoom(A_ROOM_ID_2))
        assertThat(sidePanel.isOpen).isFalse()
        assertThat(sidePanel.currentRoomId).isEqualTo(A_ROOM_ID_2.value)

        sidePanel.open()
        backstack.pop()
        backstack.pop()
        assertThat(sidePanel.isOpen).isFalse()
        assertThat(sidePanel.currentRoomId).isNull()
    }

    @Test
    fun `the dot shows for the other rooms only`() = runTest(UnconfinedTestDispatcher()) {
        val rooms = MutableStateFlow(listOf(aSummary(A_ROOM_ID, unreadMessages = 1), aSummary(A_ROOM_ID_2)))
        backgroundScope.launch { sidePanel.followConversation(backstack.elements, rooms) }
        assertThat(sidePanel.showsUnreadDot).isTrue()
        backstack.push(aRoom(A_ROOM_ID))
        assertThat(sidePanel.showsUnreadDot).isFalse()
        rooms.value = listOf(aSummary(A_ROOM_ID), aSummary(A_ROOM_ID_2, unreadMessages = 2))
        assertThat(sidePanel.showsUnreadDot).isTrue()
    }

    @Test
    fun `a muted room only has news when the user is mentioned or marked it as unread`() {
        val mode = RoomNotificationMode.MUTE
        assertThat(listOf(aSummary(A_ROOM_ID, mode, unreadMessages = 3)).hasNewsOutside(null)).isFalse()
        assertThat(listOf(aSummary(A_ROOM_ID, mode, unreadMessages = 3, unreadMentions = 1)).hasNewsOutside(null)).isTrue()
        assertThat(listOf(aSummary(A_ROOM_ID, mode, isMarkedUnread = true)).hasNewsOutside(null)).isTrue()
    }

    private fun aRoom(roomId: RoomId) = NavTarget.Room(roomIdOrAlias = roomId.toRoomIdOrAlias())

    private fun aSummary(
        roomId: RoomId,
        mode: RoomNotificationMode? = null,
        unreadMessages: Long = 0,
        unreadMentions: Long = 0,
        isMarkedUnread: Boolean = false,
    ): RoomSummary = aRoomSummary(
        info = aRoomInfo(
            id = roomId,
            userDefinedNotificationMode = mode,
            numUnreadMessages = unreadMessages,
            numUnreadMentions = unreadMentions,
            isMarkedUnread = isMarkedUnread,
        )
    )
}

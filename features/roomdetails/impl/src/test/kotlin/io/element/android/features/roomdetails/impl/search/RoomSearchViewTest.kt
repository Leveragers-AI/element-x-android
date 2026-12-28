/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.roomdetails.impl.search

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.roomdetails.impl.R
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.assertNoNodeWithText
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.ensureCalledOnceWithParam
import io.element.android.tests.testutils.pressBack
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class RoomSearchViewTest : RobolectricTest() {
    @Test
    fun `the field is focused when nothing has been searched yet`() = runAndroidComposeUiTest {
        setView(aRoomSearchState(query = "", messages = emptyList(), status = RoomSearchStatus.Idle))
        onNode(hasSetTextAction()).assertIsFocused()
        onNodeWithText(activity!!.getString(R.string.leveragers_room_search_empty_state_message)).assertExists()
    }

    @Test
    fun `clicking on back invokes the callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setView(aRoomSearchState(), onBackClick = callback)
            pressBack()
        }
    }

    @Test
    fun `clicking on a message invokes the callback`() = runAndroidComposeUiTest {
        ensureCalledOnceWithParam(EventId("\$1")) { callback ->
            setView(aRoomSearchState(messages = listOf(aRoomSearchMessage(body = "The quote"))), onMessageClick = callback)
            onNodeWithText("The quote").performClick()
        }
    }

    @Test
    fun `our own messages are shown as ours`() = runAndroidComposeUiTest {
        setView(aRoomSearchState(messages = listOf(aRoomSearchMessage(isOwn = true))))
        onNodeWithText(activity!!.getString(CommonStrings.common_you)).assertExists()
        onNodeWithText("Alice").assertDoesNotExist()
    }

    @Test
    fun `it proposes to search further instead of telling that there is nothing`() = runAndroidComposeUiTest {
        val events = EventsRecorder<RoomSearchEvent>()
        setView(aRoomSearchState(messages = emptyList(), status = RoomSearchStatus.Paused, eventSink = events))
        assertNoNodeWithText(R.string.leveragers_room_search_no_results_title)
        clickOn(R.string.leveragers_room_search_further)
        events.assertSingle(RoomSearchEvent.SearchFurther)
    }

    @Test
    fun `no results are told once everything has been searched`() = runAndroidComposeUiTest {
        setView(aRoomSearchState(messages = emptyList(), status = RoomSearchStatus.Finished))
        onNodeWithText(activity!!.getString(R.string.leveragers_room_search_no_results_title)).assertExists()
        assertNoNodeWithText(R.string.leveragers_room_search_further)
    }

    @Test
    fun `reaching the end of the list asks for more`() = runAndroidComposeUiTest {
        val events = EventsRecorder<RoomSearchEvent>()
        setView(aRoomSearchState(messages = listOf(aRoomSearchMessage()), status = RoomSearchStatus.Idle, eventSink = events))
        waitForIdle()
        events.assertSingle(RoomSearchEvent.ReachedBottom)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setView(
        state: RoomSearchState,
        onBackClick: () -> Unit = EnsureNeverCalled(),
        onMessageClick: (EventId) -> Unit = EnsureNeverCalledWithParam(),
    ) {
        setContent {
            RoomSearchView(state = state, onBackClick = onBackClick, onMessageClick = onMessageClick)
        }
    }
}

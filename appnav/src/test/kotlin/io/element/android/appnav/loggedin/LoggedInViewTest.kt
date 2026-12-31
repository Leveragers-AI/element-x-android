/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.appnav.loggedin

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.api.leveragers.FailedVoiceMessage
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.ThreadId
import io.element.android.libraries.matrix.test.A_THREAD_ID
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test
import org.robolectric.annotation.Config

class LoggedInViewTest : RobolectricTest() {
    private val events = mutableListOf<LoggedInEvent>()
    private val opened = mutableListOf<Pair<RoomId, ThreadId?>>()

    @Test
    @Config(qualifiers = "fr")
    fun `a voice message not sent can be opened`() = runAndroidComposeUiTest<ComponentActivity> {
        val failure = aFailedVoiceMessage(threadRootId = A_THREAD_ID, roomName = "Devis")
        setLoggedInView(failure)
        onNodeWithText("Votre message vocal n’est pas parti").assertExists()
        onNodeWithText("Il est gardé dans « Devis ». Ouvrez la conversation pour le renvoyer.").assertExists()
        onNodeWithText("Ouvrir").performClick()
        assertThat(opened).containsExactly(failure.roomId to A_THREAD_ID)
        assertThat(events).containsExactly(LoggedInEvent.CloseFailedVoiceMessageDialog(failure))
    }

    @Test
    fun `a voice message not sent can be left for later`() = runAndroidComposeUiTest<ComponentActivity> {
        val failure = aFailedVoiceMessage()
        setLoggedInView(failure)
        onNodeWithText("Later").performClick()
        assertThat(opened).isEmpty()
        assertThat(events).containsExactly(LoggedInEvent.CloseFailedVoiceMessageDialog(failure))
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setLoggedInView(failure: FailedVoiceMessage) = setSafeContent {
        LoggedInView(
            state = aLoggedInState(failedVoiceMessage = failure, eventSink = events::add),
            navigateToNotificationTroubleshoot = {},
            navigateToConversation = { roomId, threadRootId -> opened.add(roomId to threadRootId) },
        )
    }
}

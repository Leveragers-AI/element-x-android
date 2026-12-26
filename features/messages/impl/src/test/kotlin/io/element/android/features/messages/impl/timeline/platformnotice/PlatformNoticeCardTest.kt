/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.ComposeLocalTimelineEventRendererConfig
import io.element.android.features.messages.impl.timeline.LocalTimelineEventRendererConfig
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.Kind
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomMember
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.ui.messages.ProvideRoomMemberProfiles
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.wysiwyg.link.Link
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class PlatformNoticeCardTest : RobolectricTest() {
    private val login = Kind.ClaudeLogin(url = "https://app.leveragers.com/x")
    private val lea = UserId("@lea:example.org")
    private val clickedLinks = mutableListOf<Link>()
    private var longClicks = 0
    private var members by mutableStateOf<ImmutableList<RoomMember>>(persistentListOf())

    @Test
    fun `the button opens the address like a link of a message, and its long press is the one of the message`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard(aPlatformNoticeContent(login, personId = "@me:example.org"))
        val button = onNodeWithText("Reconnect")
        button.assertHeightIsAtLeast(48.dp)
        button.performClick()
        assertThat(clickedLinks).containsExactly(Link(url = "https://app.leveragers.com/x", text = "Reconnect"))
        button.performTouchInput { longClick() }
        assertThat(longClicks).isEqualTo(1)
        assertThat(clickedLinks).hasSize(1)
    }

    @Test
    fun `the card is described as a whole, its icon left out`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard(aPlatformNoticeContent(Kind.AppShared(by = "Ashad", app = "ventes", title = "Ventes", description = "Le mois", url = login.url)))
        onNodeWithContentDescription("Ashad just shared an app with you. Ventes. Le mois").assertExists()
        onNodeWithText("Ventes").assertDoesNotExist()
    }

    @Test
    fun `another member has no button and sees the name once the members are loaded`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard(aPlatformNoticeContent(login, personId = lea.value))
        onNode(hasClickAction()).assertDoesNotExist()
        onNodeWithContentDescription("A member's Claude account is disconnected", substring = true).assertExists()
        members = persistentListOf(aRoomMember(userId = lea, displayName = "Léa"))
        onNodeWithContentDescription("Léa's Claude account is disconnected", substring = true).assertExists()
    }

    @Test
    fun `a person who isn't a valid Matrix ID is a member`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard(aPlatformNoticeContent(login, personId = "lea"))
        onNodeWithContentDescription("A member's Claude account is disconnected", substring = true).assertExists()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setCard(content: PlatformNoticeContent) = setContent {
        val config = ComposeLocalTimelineEventRendererConfig(isComposeRendererEnabled = true, currentUserId = UserId("@me:example.org"), fontScale = 1f)
        CompositionLocalProvider(LocalTimelineEventRendererConfig provides config) {
            ProvideRoomMemberProfiles(members = members) {
                PlatformNoticeCard(content = content, onLinkClick = { clickedLinks += it }, onLongClick = { longClicks++ })
            }
        }
    }
}

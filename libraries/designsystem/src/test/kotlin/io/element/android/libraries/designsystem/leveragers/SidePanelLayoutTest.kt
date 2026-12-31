/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.designsystem.leveragers

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PANEL = "panel"
private const val CARD = "card"
private const val MESSAGES = "messages"
private const val COMPOSER = "composer"

@Config(qualifiers = "w411dp-h891dp-420dpi")
class SidePanelLayoutTest : RobolectricTest() {
    private val sidePanel = SidePanel()
    private val messagesState = LazyListState()
    private var roomClicks = 0
    private var conversationBacks = 0

    @Test
    fun `the panel is only there once open, and leaves a part of the conversation visible`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout()
        onNodeWithTag(PANEL).assertDoesNotExist()
        sidePanel.open()
        waitForIdle()
        assertThat(onNodeWithTag(PANEL).getBoundsInRoot().left).isEqualTo(0.dp)
        assertThat(cardLeft()).isGreaterThan(300.dp)
        assertThat(cardLeft()).isLessThan(400.dp)
        sidePanel.close()
        waitForIdle()
        onNodeWithTag(PANEL).assertDoesNotExist()
        assertThat(cardLeft()).isEqualTo(0.dp)
    }

    @Test
    fun `swiping right on the messages opens the panel, swiping left closes it`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout()
        swipeOn(MESSAGES, dx = 600f)
        assertThat(sidePanel.isOpen).isTrue()
        // Along a room: it isn't a tap.
        swipeOn(PANEL, dx = -600f)
        assertThat(sidePanel.isOpen).isFalse()
        assertThat(roomClicks).isEqualTo(0)
    }

    @Test
    fun `scrolling the messages, swiping left or swiping elsewhere doesn't open the panel`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout()
        swipeOn(MESSAGES, dx = 200f, dy = -600f)
        assertThat(messagesState.firstVisibleItemIndex).isGreaterThan(0)
        assertThat(sidePanel.isOpen).isFalse()
        swipeOn(MESSAGES, dx = -400f)
        assertThat(sidePanel.isOpen).isFalse()
        swipeOn(COMPOSER, dx = 600f)
        assertThat(sidePanel.isOpen).isFalse()
    }

    @Test
    fun `a tap on what remains of the conversation closes the panel, a tap on a room opens it`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout()
        sidePanel.open()
        waitForIdle()
        onNodeWithTag(PANEL).performClick()
        assertThat(roomClicks).isEqualTo(1)
        assertThat(sidePanel.isOpen).isTrue()
        onRoot().performTouchInput {
            down(topRight.copy(x = right - 20f, y = 400f))
            up()
        }
        waitForIdle()
        assertThat(sidePanel.isOpen).isFalse()
    }

    @Test
    fun `going back closes the panel first, then leaves the conversation`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout()
        sidePanel.open()
        waitForIdle()
        runOnUiThread { activity!!.onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
        assertThat(sidePanel.isOpen).isFalse()
        assertThat(conversationBacks).isEqualTo(0)
        runOnUiThread { activity!!.onBackPressedDispatcher.onBackPressed() }
        assertThat(conversationBacks).isEqualTo(1)
    }

    @Test
    fun `going back closes the panel first after another screen covered everything too`() = runAndroidComposeUiTest<ComponentActivity> {
        var areSettingsShown by mutableStateOf(false)
        setContent { if (!areSettingsShown) TestedLayout() }
        sidePanel.open()
        waitForIdle()
        areSettingsShown = true
        waitForIdle()
        areSettingsShown = false
        waitForIdle()
        runOnUiThread { activity!!.onBackPressedDispatcher.onBackPressed() }
        waitForIdle()
        assertThat(sidePanel.isOpen).isFalse()
        assertThat(conversationBacks).isEqualTo(0)
    }

    @Test
    fun `a drag taken over by the system puts the conversation back`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout()
        onNodeWithTag(MESSAGES).performTouchInput {
            down(centerLeft.copy(x = 100f))
            moveBy(Offset(100f, 0f))
            moveBy(Offset(150f, 0f))
            cancel()
        }
        waitForIdle()
        assertThat(sidePanel.isOpen).isFalse()
        assertThat(sidePanel.dragTranslation).isNull()
        assertThat(cardLeft()).isEqualTo(0.dp)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE) // The other one doesn't compute what is covered
    fun `for TalkBack, the open panel hides the conversation behind a button closing it`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout()
        assertThat(isComposerVisibleToTalkBack()).isTrue()
        sidePanel.open()
        waitForIdle()
        assertThat(isComposerVisibleToTalkBack()).isFalse()
        onNodeWithContentDescription(activity!!.getString(CommonStrings.action_close)).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        assertThat(sidePanel.isOpen).isFalse()
        assertThat(isComposerVisibleToTalkBack()).isTrue()
    }

    @Test
    fun `from right to left, the panel is on the right and the gestures follow it`() = runAndroidComposeUiTest<ComponentActivity> {
        setLayout(LayoutDirection.Rtl)
        swipeOn(MESSAGES, dx = 600f)
        assertThat(sidePanel.isOpen).isFalse()
        swipeOn(MESSAGES, dx = -600f)
        assertThat(sidePanel.isOpen).isTrue()
        assertThat(cardLeft()).isLessThan((-300).dp)
        swipeOn(PANEL, dx = 600f)
        assertThat(sidePanel.isOpen).isFalse()
    }

    @Test
    fun `the panel comes from its own side of the screen`() {
        for (direction in LayoutDirection.entries) {
            runAndroidComposeUiTest<ComponentActivity> {
                setLayout(direction)
                sidePanel.drag(20f)
                waitForIdle()
                val panel = onNodeWithTag(PANEL).getBoundsInRoot()
                if (direction == LayoutDirection.Ltr) {
                    assertThat(panel.left).isLessThan(0.dp)
                } else {
                    assertThat(panel.right).isGreaterThan(onRoot().getBoundsInRoot().right)
                }
                sidePanel.close()
            }
        }
    }

    @Test
    fun `turning the phone keeps the panel open, and the conversation is whole again once it closes`() = runAndroidComposeUiTest<ComponentActivity> {
        var size by mutableStateOf(DpSize(400.dp, 800.dp))
        setLayout(size = { size })
        sidePanel.open()
        waitForIdle()
        size = DpSize(800.dp, 400.dp)
        waitForIdle()
        assertThat(sidePanel.isOpen).isTrue()
        assertThat((cardLeft() - onNodeWithTag(PANEL).getBoundsInRoot().left).value).isWithin(0.5f).of(380f)
        sidePanel.close()
        waitForIdle()
        onNodeWithTag(PANEL).assertDoesNotExist()
        with(onNodeWithTag(CARD, useUnmergedTree = true).getBoundsInRoot()) { assertThat((right - left).value).isWithin(0.5f).of(800f) }
    }

    private fun AndroidComposeUiTest<ComponentActivity>.isComposerVisibleToTalkBack(): Boolean {
        val node = onNodeWithTag(COMPOSER, useUnmergedTree = true).fetchSemanticsNode()
        val view = (node.root as ViewRootForTest).view
        return view.accessibilityNodeProvider.createAccessibilityNodeInfo(node.id)?.isVisibleToUser == true
    }

    private fun AndroidComposeUiTest<ComponentActivity>.cardLeft() = onNodeWithTag(CARD, useUnmergedTree = true).getBoundsInRoot().left

    private fun AndroidComposeUiTest<ComponentActivity>.swipeOn(tag: String, dx: Float, dy: Float = 0f) {
        onNodeWithTag(tag).performTouchInput {
            val start = if (dx > 0) centerLeft.copy(x = 100f) else centerRight.copy(x = right - 100f)
            swipe(start, start.copy(x = start.x + dx, y = start.y + dy), durationMillis = 300)
        }
        waitForIdle()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setLayout(
        direction: LayoutDirection = LayoutDirection.Ltr,
        size: () -> DpSize? = { null },
    ) {
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                TestedLayout(size()?.let { Modifier.requiredSize(it) } ?: Modifier)
            }
        }
        waitForIdle()
    }

    @Composable
    private fun TestedLayout(modifier: Modifier = Modifier) {
        SidePanelLayout(sidePanel = sidePanel, isEnabled = true, modifier = modifier) {
            if (isPanelVisible) {
                Panel(isFullWidth = false) {
                    Box(Modifier.fillMaxSize().testTag(PANEL).clickable { roomClicks++ })
                }
            }
            Card {
                // As in the conversation.
                BackHandler(enabled = !sidePanel.isOpen) { conversationBacks++ }
                Column(Modifier.fillMaxSize().testTag(CARD)) {
                    Box(Modifier.weight(1f).opensSidePanelOnSwipe(sidePanel)) {
                        LazyColumn(Modifier.fillMaxSize().testTag(MESSAGES), state = messagesState) {
                            items(100) { Box(Modifier.fillMaxWidth().height(50.dp)) }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(60.dp).testTag(COMPOSER))
                }
            }
        }
    }
}

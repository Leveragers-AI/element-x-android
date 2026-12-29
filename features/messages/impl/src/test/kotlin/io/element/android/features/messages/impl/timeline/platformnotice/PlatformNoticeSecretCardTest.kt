/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import android.content.ClipboardManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.core.content.getSystemService
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
class PlatformNoticeSecretCardTest : RobolectricTest() {
    private val value = "  first line \n\tsecond line  "
    private val secret = aPlatformNoticeSecret(value = value, expiresAt = 60_000)
    private var longClicks = 0
    private var isOnScreen by mutableStateOf(true)

    @Test
    fun `a masked secret is in no description, its value shows as it is and hides again`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard()
        onNodeWithContentDescription("Clé de récupération de Renaud").assertExists()
        onNodeWithContentDescription("Disappears at 13:24").assertExists()
        assertThat(semantics()).doesNotContain("line")
        onNodeWithText("Show").performClick()
        onNodeWithText(value).assertExists()
        onNodeWithText("Hide").performClick()
        onNodeWithText("Show").assertExists()
        assertThat(semantics()).doesNotContain("line")
    }

    @Test
    fun `a secret is masked again when it comes back on screen`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard()
        onNodeWithText("Show").performClick()
        onNodeWithText(value).assertExists()
        isOnScreen = false
        waitForIdle()
        isOnScreen = true
        onNodeWithText("Show").assertExists()
        onNodeWithText(value).assertDoesNotExist()
    }

    @Test
    fun `a masked secret is copied as it is, flagged as sensitive`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard()
        onNodeWithText("Copy").performClick()
        onNodeWithText("Copied").assertExists()
        onNodeWithText("Show").assertExists()
        assertClipboard(value)
        mainClock.advanceTimeBy(3_000)
        onNodeWithText("Copy").assertExists()
    }

    // Without the magnifier of the selection (Android 9), which Robolectric can't close.
    @Config(sdk = [Build.VERSION_CODES.O_MR1])
    @Test
    fun `a long press on the value selects it, and what is copied from there is sensitive too`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard(value = "firstsecond")
        onNodeWithText("Show").performClick()
        onNodeWithText("firstsecond").performTouchInput { longClick(centerLeft) }
        assertThat(longClicks).isEqualTo(0)
        onNodeWithText("firstsecond").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.C) } }
        waitForIdle()
        assertClipboard("firstsecond")
        // The rest of the card keeps the long press of the message.
        onNodeWithText("Hide").performTouchInput { longClick() }
        assertThat(longClicks).isEqualTo(1)
    }

    @Test
    fun `a secret on screen goes away on its own when it expires`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard()
        onNodeWithText("Show").performClick()
        mainClock.advanceTimeBy(50_000)
        onNodeWithText(value).assertExists()
        mainClock.advanceTimeBy(10_000)
        assertExpired()
    }

    @Test
    fun `an expired secret has neither value nor buttons`() = runAndroidComposeUiTest<ComponentActivity> {
        setCard(openedAt = 60_000)
        assertExpired()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.assertExpired() {
        onNodeWithContentDescription("Clé de récupération de Renaud. This secret is no longer shown").assertExists()
        onNodeWithContentDescription("Disappears", substring = true).assertDoesNotExist()
        onNode(hasClickAction() and !isBubble).assertDoesNotExist()
        assertThat(semantics()).doesNotContain("line")
    }

    private fun AndroidComposeUiTest<ComponentActivity>.assertClipboard(text: String) {
        val clip = checkNotNull(activity?.getSystemService<ClipboardManager>()?.primaryClip)
        assertThat(clip.getItemAt(0).text.toString()).isEqualTo(text)
        assertThat(clip.description.extras.getBoolean("android.content.extra.IS_SENSITIVE")).isTrue()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.semantics() = onRoot(useUnmergedTree = true).printToString(maxDepth = Int.MAX_VALUE)

    /** The card in a bubble with the long press of the message. The clock of the phone is the one of the test. */
    private fun AndroidComposeUiTest<ComponentActivity>.setCard(value: String = this@PlatformNoticeSecretCardTest.value, openedAt: Long = 0) {
        val secret = secret.copy(value = value)
        val start = mainClock.currentTime
        val now = { openedAt + mainClock.currentTime - start }
        setContent {
            // As in the timeline, what is saveable comes back with the message.
            rememberSaveableStateHolder().let { holder ->
                if (isOnScreen) {
                    holder.SaveableStateProvider("message") {
                        Box(modifier = Modifier.testTag(BUBBLE).combinedClickable(onLongClick = { longClicks++ }, onClick = {})) {
                            PlatformNoticeSecretCard(
                                content = aPlatformNoticeContent(secret),
                                secret = secret,
                                onLongClick = { longClicks++ },
                                now = now,
                            )
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val BUBBLE = "bubble"
        val isBubble = hasTestTag(BUBBLE)
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.textcomposer

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.height
import androidx.core.view.descendants
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.ui.messages.reply.InReplyToDetailsPreviewParam
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.textcomposer.model.MessageComposerMode
import io.element.android.libraries.textcomposer.model.VoiceMessageRecorderEvent
import io.element.android.libraries.textcomposer.model.VoiceMessageState
import io.element.android.libraries.textcomposer.model.aTextEditorStateMarkdown
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.wysiwyg.display.TextDisplay
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val SHORT_TEXT = "Bonjour"

// On one line over the whole width of the capsule, but not between its buttons.
private const val MEDIUM_TEXT = "Bonjour, je regarde ce point dès demain"

// The real sizes of the texts, on the screen of a phone.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class FloatingComposerTest : RobolectricTest() {
    private var composerMode by mutableStateOf<MessageComposerMode>(MessageComposerMode.Normal)
    private var voiceMessageState by mutableStateOf<VoiceMessageState>(VoiceMessageState.Idle)
    private val recorderEvents = mutableListOf<VoiceMessageRecorderEvent>()
    private var sentMessages = 0
    private var sentVoiceMessages = 0

    @Test
    fun `a short message stays between the buttons`() = runAndroidComposeUiTest<ComponentActivity> {
        setComposer(SHORT_TEXT)
        assertThat(textBounds().left).isAtLeast(attachmentBounds().right)
        assertThat(textBounds().right).isAtMost(recordBounds().left)
        assertThat(textBounds().top).isLessThan(sendBounds().bottom)
    }

    @Test
    fun `a message on several lines goes above the buttons and stays there`() = runAndroidComposeUiTest<ComponentActivity> {
        setComposer(SHORT_TEXT)
        val field = editText()
        field.setText(MEDIUM_TEXT)
        waitForIdle()
        assertAboveButtons()
        // A single line there: it must not come back down for that.
        assertThat(field.lineCount).isEqualTo(1)
        assertThat(textBounds().height).isLessThan(sendBounds().height)

        field.setText("Bonjour\n")
        waitForIdle()
        assertAboveButtons()

        field.setText(SHORT_TEXT)
        waitForIdle()
        assertThat(textBounds().left).isAtLeast(attachmentBounds().right)
        // The same field all along: it keeps the keyboard.
        assertThat(editText()).isSameInstanceAs(field)
    }

    @Test
    fun `the text is above the buttons while replying and editing, in the same field`() = runAndroidComposeUiTest<ComponentActivity> {
        setComposer(SHORT_TEXT)
        val field = editText()
        composerMode = aReply()
        waitForIdle()
        assertAboveButtons()
        recordBounds()
        composerMode = aMessageComposerModeEdit()
        waitForIdle()
        assertAboveButtons(endButton = CommonStrings.action_send_edited_message)
        onNodeWithContentDescription(getString(CommonStrings.a11y_voice_message_record)).assertDoesNotExist()
        composerMode = MessageComposerMode.Normal
        waitForIdle()
        assertThat(textBounds().left).isAtLeast(attachmentBounds().right)
        assertThat(editText()).isSameInstanceAs(field)
    }

    @Test
    fun `a voice message can be recorded and sent while a text waits behind it`() = runAndroidComposeUiTest<ComponentActivity> {
        setComposer(MEDIUM_TEXT)
        onNodeWithContentDescription(getString(CommonStrings.a11y_voice_message_record)).performClick()
        assertThat(recorderEvents).containsExactly(VoiceMessageRecorderEvent.Start)

        voiceMessageState = VoiceMessageState.Recording(duration = 1.seconds, levels = persistentListOf(0.5f))
        waitForIdle()
        endDoubleTap()
        onNodeWithContentDescription(getString(R.string.voice_message_pause)).performClick()
        assertThat(recorderEvents).containsExactly(VoiceMessageRecorderEvent.Start, VoiceMessageRecorderEvent.Stop).inOrder()

        voiceMessageState = aPausedVoiceMessage()
        waitForIdle()
        endDoubleTap()
        onNodeWithContentDescription(getString(CommonStrings.action_send_voice_message)).performClick()
        assertThat(sentVoiceMessages).isEqualTo(1)
        assertThat(sentMessages).isEqualTo(0)

        voiceMessageState = VoiceMessageState.Idle
        waitForIdle()
        endDoubleTap()
        assertThat(editText().text.toString()).isEqualTo(MEDIUM_TEXT)
        onNodeWithContentDescription(getString(CommonStrings.action_send_message)).performClick()
        assertThat(sentMessages).isEqualTo(1)
    }

    @Test
    fun `a voice message is paused, resumed and sent without moving the finger, and a double tap only counts once`() =
        runAndroidComposeUiTest<ComponentActivity> {
            setComposer(SHORT_TEXT)
            val resume = getString(R.string.voice_message_resume)
            val pause = getString(R.string.voice_message_pause)
            val place = recordBounds()
            voiceMessageState = VoiceMessageState.Recording(duration = 1.seconds, levels = persistentListOf(0.5f))
            waitForIdle()
            assertThat(onNodeWithContentDescription(pause).getBoundsInRoot().left).isEqualTo(place.left)
            onNodeWithContentDescription(pause).performClick()
            onNodeWithContentDescription(getString(CommonStrings.a11y_delete), useUnmergedTree = true).performClick()
            onNodeWithContentDescription(getString(CommonStrings.action_send_voice_message)).performClick()
            assertThat(recorderEvents).isEmpty()
            assertThat(sentVoiceMessages).isEqualTo(0)

            endDoubleTap()
            onNodeWithContentDescription(pause).performClick()
            voiceMessageState = aPausedVoiceMessage()
            waitForIdle()
            assertThat(onNodeWithContentDescription(resume).getBoundsInRoot().left).isEqualTo(place.left)
            onNodeWithContentDescription(resume).performClick()
            assertThat(recorderEvents).containsExactly(VoiceMessageRecorderEvent.Stop)

            endDoubleTap()
            onNodeWithContentDescription(resume).performClick()
            assertThat(recorderEvents).containsExactly(VoiceMessageRecorderEvent.Stop, VoiceMessageRecorderEvent.Start).inOrder()

            // Straight from the recording
            voiceMessageState = VoiceMessageState.Recording(duration = 2.seconds, levels = persistentListOf(0.5f))
            waitForIdle()
            endDoubleTap()
            onNodeWithContentDescription(getString(CommonStrings.action_send_voice_message)).performClick()
            assertThat(sentVoiceMessages).isEqualTo(1)
        }

    @Test
    fun `a voice message being sent only shows it, and a failure can be listened to and sent again`() = runAndroidComposeUiTest<ComponentActivity> {
        setComposer("")
        voiceMessageState = aPausedVoiceMessage().copy(isSending = true, canResume = false)
        waitForIdle()
        endDoubleTap()
        onNodeWithContentDescription(getString(CommonStrings.common_sending), useUnmergedTree = true).assertIsDisplayed()
        onNodeWithContentDescription(getString(R.string.voice_message_resume)).assertDoesNotExist()
        onNodeWithContentDescription(getString(CommonStrings.a11y_delete), useUnmergedTree = true).assertDoesNotExist()
        onNodeWithContentDescription(getString(CommonStrings.action_send_voice_message)).performClick()
        assertThat(sentVoiceMessages).isEqualTo(0)

        voiceMessageState = aPausedVoiceMessage().copy(hasFailed = true, canResume = false)
        waitForIdle()
        endDoubleTap()
        onNodeWithText(getString(R.string.voice_message_not_sent)).assertIsDisplayed()
        onNodeWithContentDescription(getString(R.string.voice_message_resume)).assertDoesNotExist()
        onNodeWithContentDescription(getString(R.string.voice_message_listen), useUnmergedTree = true).assertIsDisplayed()
        onNodeWithContentDescription(getString(CommonStrings.a11y_delete), useUnmergedTree = true).assertIsDisplayed()
        onNodeWithContentDescription(getString(CommonStrings.action_send_voice_message)).performClick()
        assertThat(sentVoiceMessages).isEqualTo(1)
    }

    private fun endDoubleTap() = ShadowSystemClock.advanceBy(Duration.ofSeconds(1))

    private fun aPausedVoiceMessage() = VoiceMessageState.Preview(
        isSending = false,
        hasFailed = false,
        canResume = true,
        isPlaying = false,
        showCursor = false,
        playbackProgress = 0f,
        time = 1.seconds,
        duration = 1.seconds,
        waveform = persistentListOf(0.5f),
    )

    private fun aReply() = aMessageComposerModeReply(InReplyToDetailsPreviewParam().values.first())

    private fun AndroidComposeUiTest<ComponentActivity>.assertAboveButtons(endButton: Int = CommonStrings.action_send_message) {
        val text = textBounds()
        assertThat(text.bottom).isAtMost(attachmentBounds().top)
        assertThat(text.left).isLessThan(attachmentBounds().right)
        assertThat(text.right).isGreaterThan(bounds(endButton).left)
    }

    private fun AndroidComposeUiTest<ComponentActivity>.textBounds() = onNodeWithTag(TestTags.textEditor.value).getBoundsInRoot()

    private fun AndroidComposeUiTest<ComponentActivity>.attachmentBounds() =
        onNodeWithContentDescription(activity!!.getString(R.string.rich_text_editor_a11y_add_attachment)).getBoundsInRoot()

    private fun AndroidComposeUiTest<ComponentActivity>.recordBounds() = bounds(CommonStrings.a11y_voice_message_record)

    private fun AndroidComposeUiTest<ComponentActivity>.sendBounds() = bounds(CommonStrings.action_send_message)

    private fun AndroidComposeUiTest<ComponentActivity>.bounds(contentDescription: Int): DpRect =
        onNodeWithContentDescription(getString(contentDescription)).assertIsDisplayed().getBoundsInRoot()

    private fun AndroidComposeUiTest<ComponentActivity>.editText(): EditText =
        (activity!!.window.decorView as ViewGroup).descendants.filterIsInstance<EditText>().single { it.visibility == View.VISIBLE }

    private fun AndroidComposeUiTest<ComponentActivity>.getString(resId: Int): String = activity!!.getString(resId)

    private fun AndroidComposeUiTest<ComponentActivity>.setComposer(text: String) {
        val state = aTextEditorStateMarkdown(initialText = text, initialFocus = true)
        setContent {
            Box(modifier = Modifier.height(IntrinsicSize.Min)) {
                TextComposer(
                    state = state,
                    voiceMessageState = voiceMessageState,
                    composerMode = composerMode,
                    onRequestFocus = {},
                    onSendMessage = { sentMessages++ },
                    onResetComposerMode = {},
                    onAddAttachment = {},
                    onDismissTextFormatting = {},
                    onVoiceRecorderEvent = { recorderEvents.add(it) },
                    onVoicePlayerEvent = {},
                    onSendVoiceMessage = { sentVoiceMessages++ },
                    onDeleteVoiceMessage = {},
                    onError = {},
                    onTyping = {},
                    onReceiveSuggestion = {},
                    onSelectRichContent = null,
                    resolveMentionDisplay = { _, _ -> TextDisplay.Plain },
                    resolveAtRoomMentionDisplay = { TextDisplay.Plain },
                )
            }
        }
        waitForIdle()
    }
}

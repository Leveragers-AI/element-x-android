/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.copy.MessageCopy
import io.element.android.features.messages.impl.fixtures.aTimelineItemContentFactory
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextContent
import io.element.android.features.messages.impl.timeline.model.event.canBeCopied
import io.element.android.features.messages.impl.timeline.model.event.canBeForwarded
import io.element.android.libraries.matrix.api.timeline.item.event.EmoteMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.MessageType
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.test.timeline.aMessageContent
import io.element.android.libraries.matrix.test.timeline.aProfileDetails
import io.element.android.libraries.matrix.test.timeline.anEventTimelineItem
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Leveragers: the cases of `PlatformNoticeTimelineItemFactoryTests` in the iOS app. */
class PlatformNoticeContentTest : RobolectricTest() {
    private val factory = aTimelineItemContentFactory()

    @Test
    fun `a text and a notice with the platform's facts give the same card, which keeps the message's text`() = runTest {
        val text = factory.create(anEvent(TextMessageType(BODY, null), NOTICE_JSON)) as TimelineItemTextContent
        val notice = factory.create(anEvent(NoticeMessageType(BODY, null), NOTICE_JSON)) as TimelineItemNoticeContent
        val expected = PlatformNoticeContent(PlatformNotice(PlatformNotice.Kind.UsageRestored), agentName = "Kimi", sentAt = 12, resetTime = null)
        listOf<TimelineItemTextBasedContent>(text, notice).forEach { content ->
            assertThat(content.platformNotice).isEqualTo(expected)
            assertThat(content.isPlatformNotice()).isTrue()
            assertThat(content.body).isEqualTo(BODY)
            assertThat(content.canBeCopied()).isTrue()
            assertThat(content.canBeForwarded()).isTrue()
            assertThat(MessageCopy.of(content.body, content.htmlBody).text).isEqualTo(BODY)
        }
    }

    @Test
    fun `a message without the platform's facts stays as it was`() = runTest {
        listOf(PLAIN_JSON, null).forEach { json ->
            listOf(TextMessageType(BODY, null), NoticeMessageType(BODY, null)).forEach { type ->
                assertThat(factory.create(anEvent(type, json)).isPlatformNotice()).isFalse()
            }
        }
        assertThat(factory.create(anEvent(EmoteMessageType(BODY, null), NOTICE_JSON)).isPlatformNotice()).isFalse()
    }

    @Test
    fun `the summary of a thread keeps the text`() = runTest {
        val event = anEvent(TextMessageType(BODY, null), NOTICE_JSON)
        val content = factory.create(event.content, event.eventId, event.isEditable, event.sender, event.senderProfile)
        assertThat(content.isPlatformNotice()).isFalse()
        assertThat((content as TimelineItemTextContent).body).isEqualTo(BODY)
    }

    @Test
    fun `the time a limit resets is formatted and an agent without a name has none`() = runTest {
        val json = """{"content":{"com.leveragers.notice":{"kind":"usage_limit","resets_at":1000}}}"""
        val content = factory.create(anEvent(TextMessageType(BODY, null), json, agentName = null)) as TimelineItemTextContent
        assertThat(content.platformNotice?.resetTime).isEqualTo("1000 TimeOnly false")
        assertThat(content.platformNotice?.agentName).isNull()
    }

    @Test
    fun `the time a secret disappears is formatted, and its value is only in the card`() = runTest {
        val json = """{"content":{"com.leveragers.notice":{"kind":"secret","title":"Clé","value":"not-in-the-text","expires_at":1000}}}"""
        val content = factory.create(anEvent(TextMessageType(BODY, null), json)) as TimelineItemTextContent
        assertThat(content.platformNotice?.expiryTime).isEqualTo("1000 TimeOnly false")
        assertThat(content.platformNotice?.notice?.kind).isEqualTo(PlatformNotice.Kind.Secret("Clé", "not-in-the-text", 1000))
        listOf(content.body, content.plainText, content.formattedBody.toString(), MessageCopy.of(content.body, content.htmlBody).text).forEach {
            assertThat(it).isEqualTo(BODY)
        }
        assertThat(content.toString()).doesNotContain("not-in-the-text")
    }

    private fun anEvent(type: MessageType, json: String?, agentName: String? = "Kimi") = anEventTimelineItem(
        content = aMessageContent(body = BODY, messageType = type),
        senderProfile = aProfileDetails(displayName = agentName),
        timestamp = 12,
        latestJsonProvider = { json },
    )

    private companion object {
        const val BODY = "The whole text"
        const val NOTICE_JSON = """{"content":{"body":"The whole text","com.leveragers.notice":{"v":1,"kind":"usage_restored"}}}"""
        const val PLAIN_JSON = """{"content":{"body":"The whole text"}}"""
    }
}

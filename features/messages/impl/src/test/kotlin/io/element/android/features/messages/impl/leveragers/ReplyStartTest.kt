/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemRedactedContent
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemStateEventContent
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.OwnReadReceipt
import org.junit.Test

class ReplyStartTest {
    @Test
    fun `a reply is read from its first message, as long as its parts are 15 seconds apart at most`() {
        fun startOf(vararg seconds: Int) = startAfter(*seconds.map { message("$it", at = it) }.toTypedArray())
        assertThat(startOf(0)).isEqualTo("0")
        assertThat(startOf(0, 10, 20)).isEqualTo("0")
        assertThat(startOf(0, 14, 28)).isEqualTo("0")
        assertThat(startOf(0, 15)).isEqualTo("0")
        assertThat(startOf(0, 16)).isEqualTo("16")
        assertThat(startOf(0, 14, 30)).isEqualTo("30")
    }

    @Test
    fun `a message from somebody else is a reply of its own`() {
        assertThat(startAfter(message("a", at = 0), message("b", sender = "@bob:matrix.org", at = 5))).isEqualTo("b")
    }

    @Test
    fun `the user's own message ends the reply`() {
        val a = message("a", at = 0)
        val mine = message("mine", isMine = true, at = 5)
        assertThat(startAfter(a, mine)).isNull()
        assertThat(startAfter(a, mine, message("b", at = 6))).isEqualTo("b")
    }

    @Test
    fun `a room opens at the first unread message`() {
        val messages = listOf(message("1", at = 0), message("2", at = 60), message("3", at = 120))
        assertThat(ReplyStart.unread(messages, receipt("3"))).isNull()
        assertThat(ReplyStart.unread(messages, receipt("2"))?.id?.value).isEqualTo("3")
        assertThat(ReplyStart.unread(messages, receipt("1"))?.id?.value).isEqualTo("2")
    }

    @Test
    fun `unread messages more than 10 minutes apart aren't read together`() {
        val messages = listOf(message("read", at = 0), message("old", at = 60), message("1", at = 661), message("2", at = 1261))
        assertThat(ReplyStart.unread(messages, receipt("read"))?.id?.value).isEqualTo("1")
    }

    @Test
    fun `the user's last message was followed, whatever the receipt says`() {
        val messages = listOf(message("1", at = 0), message("mine", isMine = true, at = 10), message("2", at = 20))
        assertThat(ReplyStart.unread(messages, receipt(null))?.id?.value).isEqualTo("2")
        assertThat(ReplyStart.unread(messages.dropLast(1), receipt(null))).isNull()
    }

    @Test
    fun `a receipt on something that isn't a loaded message counts by its date`() {
        val messages = listOf(message("1", at = 0), message("2", at = 60))
        assertThat(ReplyStart.unread(messages, receipt("reaction", at = 30))?.id?.value).isEqualTo("2")
    }

    @Test
    fun `a part that comes after the unread ones belongs to the same reply`() {
        val unread = ReplyStart.unread(listOf(message("1", at = 0), message("2", at = 60)), receipt(null))
        assertThat(ReplyStart.next(unread, message("3", at = 70))?.id?.value).isEqualTo("1")
    }

    @Test
    fun `back in the app, the start is the first message missed, whatever the time between them`() {
        val messages = listOf(message("seen", at = 0), message("1", at = 60), message("2", at = 3600))
        assertThat(ReplyStart.unread(messages, receipt = null, sinceMillis = millis(30))?.id?.value).isEqualTo("1")
        // They were read on another device
        assertThat(ReplyStart.unread(messages, receipt("2"), sinceMillis = millis(30))).isNull()
    }

    @Test
    fun `only what somebody wrote counts as a message, oldest first`() {
        val newest = aTimelineItemEvent()
        val oldest = aTimelineItemEvent()
        val items = listOf(
            newest,
            aTimelineItemEvent(content = TimelineItemRedactedContent),
            aTimelineItemEvent(content = aTimelineItemStateEventContent()),
            oldest,
        )
        assertThat(items.toReplyMessages().map { it.id }).containsExactly(oldest.id, newest.id).inOrder()
    }

    private fun startAfter(vararg messages: ReplyStart.Message): String? {
        return messages.fold<_, ReplyStart?>(null) { held, message -> ReplyStart.next(held, message) }?.id?.value
    }

    private fun message(id: String, sender: String = "@agent:matrix.org", isMine: Boolean = false, at: Int) = ReplyStart.Message(
        id = UniqueId(id),
        eventId = EventId("\$$id"),
        senderId = UserId(sender),
        isMine = isMine,
        sentMillis = millis(at),
    )

    private fun receipt(id: String?, at: Int = -1) = OwnReadReceipt(eventId = id?.let { EventId("\$$it") }, timestamp = millis(at))

    private fun millis(seconds: Int) = 1_000_000_000L + seconds * 1_000L
}

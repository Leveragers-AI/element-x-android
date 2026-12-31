/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import io.element.android.appconfig.LeveragersConfig
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemEventContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextBasedContent
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextContent
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.matrix.api.timeline.item.event.EventTimelineItem
import io.element.android.libraries.matrix.api.timeline.item.event.MessageContent
import io.element.android.libraries.matrix.api.timeline.item.event.NoticeMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.TextMessageType
import io.element.android.libraries.matrix.api.timeline.item.event.getDisplayName

/** Leveragers: what the card of a platform's message needs from its event. */
data class PlatformNoticeContent(
    val notice: PlatformNotice,
    /** The name of the agent who posts the message, if it has one. */
    val agentName: String?,
    val sentAt: Long,
    /** The time a usage limit resets, already formatted. */
    val resetTime: String?,
    /** The time a secret disappears, already formatted. */
    val expiryTime: String? = null,
)

/** Whether this message is shown as a card, which then takes the place of the bubble. */
fun TimelineItemEventContent.isPlatformNotice(): Boolean = this is TimelineItemTextBasedContent && platformNotice != null

/** Attaches the facts of [event] to its content when the platform posted some, see [LeveragersConfig.HAS_PLATFORM_NOTICE_CARDS]. */
fun TimelineItemEventContent.withPlatformNotice(event: EventTimelineItem, dateFormatter: DateFormatter): TimelineItemEventContent {
    val messageType = (event.content as? MessageContent)?.type
    if (!LeveragersConfig.HAS_PLATFORM_NOTICE_CARDS || messageType !is TextMessageType && messageType !is NoticeMessageType) return this
    val notice = PlatformNotice.fromEventJson(event.latestJsonProvider()) ?: return this
    val platformNotice = PlatformNoticeContent(
        notice = notice,
        agentName = event.senderProfile.getDisplayName()?.takeIf { it.isNotBlank() },
        sentAt = event.timestamp,
        resetTime = (notice.kind as? PlatformNotice.Kind.UsageLimit)?.resetsAt?.let { dateFormatter.format(it, DateFormatterMode.TimeOnly) },
        expiryTime = (notice.kind as? PlatformNotice.Kind.Secret)?.expiresAt?.let { dateFormatter.format(it, DateFormatterMode.TimeOnly) },
    )
    return when (this) {
        is TimelineItemTextContent -> copy(platformNotice = platformNotice)
        is TimelineItemNoticeContent -> copy(platformNotice = platformNotice)
        else -> this
    }
}

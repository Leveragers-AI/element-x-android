/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.features.messages.impl.timeline.LocalTimelineEventRendererConfig
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineItemReactions
import io.element.android.features.messages.impl.timeline.components.ATimelineItemEventRow
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.HeldReason
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.Kind
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.preview.WithFontScale
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomMember
import io.element.android.libraries.matrix.ui.messages.ProvideRoomMemberProfiles
import io.element.android.libraries.previewutils.room.aRoomMember
import io.element.android.libraries.previewutils.room.aRoomMemberList
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class PlatformNoticeCards(val kinds: List<Kind>, val personId: String? = null, val fontScale: Float = 1f)

class PlatformNoticeCardsPreviewParam : PreviewParameterProvider<PlatformNoticeCards> {
    override val values = sequenceOf(
        // The person concerned.
        PlatformNoticeCards(kinds = aPlatformNoticeKindList().take(6)),
        PlatformNoticeCards(kinds = aPlatformNoticeKindList().drop(6)),
        // Another member.
        PlatformNoticeCards(kinds = aPlatformNoticeKindList().take(6), personId = "@alice:server.org"),
        PlatformNoticeCards(kinds = aPlatformNoticeKindList().drop(6), personId = "@alice:server.org"),
        // Someone who isn't in the room.
        PlatformNoticeCards(kinds = listOf(Kind.ClaudeRestored, Kind.MessageUnread), personId = "@gone:server.org"),
        // Large text.
        PlatformNoticeCards(kinds = aPlatformNoticeKindList().take(3), fontScale = 2f),
    )
}

private const val PREVIEW_URL = "https://app.leveragers.com/x"
private const val PREVIEW_SENT_AT = 1_766_487_600_000L

internal fun aPlatformNoticeKindList(): List<Kind> = listOf(
    Kind.AppShared(by = "Ashad Hosenbocus", app = "lectures", title = "Lectures", description = "Les livres en cours dans l'équipe", url = PREVIEW_URL),
    Kind.SkillShared(by = "Ashad Hosenbocus", title = "relances", url = PREVIEW_URL),
    Kind.KeyRequest(service = "Axonaut", minutes = 15, url = PREVIEW_URL),
    Kind.ConnectRequest(service = "Gmail", minutes = 15, url = PREVIEW_URL),
    Kind.IntegrationBroken(service = "Gmail", account = "lea@example.org", url = PREVIEW_URL),
    Kind.ClaudeLogin(url = PREVIEW_URL),
    Kind.ClaudeRestored,
    Kind.UsageLimit(resetsAt = PREVIEW_SENT_AT + 60_000, willResume = true),
    Kind.UsageRestored,
    Kind.MessageHeld(reason = HeldReason.Limit, url = null),
    Kind.MessageHeld(reason = HeldReason.ClaudeLogin, url = PREVIEW_URL),
    Kind.MessageUnread,
    Kind.MessageFailed,
)

internal fun aPlatformNoticeSecret(
    value: String = "EsTx ABcd 1234 efGH 5678 ijKL 9012 mnOP 3456 qrST 7890 uvWX",
    expiresAt: Long = PREVIEW_SENT_AT + 900_000,
) = Kind.Secret(title = "Clé de récupération de Renaud", value = value, expiresAt = expiresAt)

internal fun aPlatformNoticeContent(
    kind: Kind,
    personId: String? = null,
    agentName: String? = "Kimi",
) = PlatformNoticeContent(
    notice = PlatformNotice(kind = kind, personId = personId),
    agentName = agentName,
    sentAt = PREVIEW_SENT_AT,
    resetTime = (kind as? Kind.UsageLimit)?.resetsAt?.let { "15:00" },
    expiryTime = (kind as? Kind.Secret)?.let { "13:24" },
)

@Preview(name = "Day", heightDp = 1500)
@Preview(name = "Night", heightDp = 1500, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun PlatformNoticeCardsPreview(@PreviewParameter(PlatformNoticeCardsPreviewParam::class) state: PlatformNoticeCards) = ElementPreview {
    WithFontScale(state.fontScale) {
        CardsColumn(state)
    }
}

@Preview(widthDp = 840, heightDp = 1500)
@Composable
internal fun PlatformNoticeCardsTabletPreview() = ElementPreview {
    CardsColumn(PlatformNoticeCards(kinds = aPlatformNoticeKindList().take(6)))
}

@PreviewsDayNight
@Composable
internal fun NamesakesColumnPreview() = ElementPreview {
    NamesakesColumn()
}

@PreviewsDayNight
@Composable
internal fun SecretCardsColumnPreview() = ElementPreview {
    SecretCardsColumn()
}

@Preview
@Composable
internal fun SecretCardsColumnLargeTextPreview() = ElementPreview {
    WithFontScale(2f) {
        SecretCardsColumn()
    }
}

/** Masked, shown, then expired. */
@Composable
private fun SecretCardsColumn() {
    val secret = aPlatformNoticeSecret()
    val content = aPlatformNoticeContent(secret)
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PlatformNoticeSecretCard(content = content, secret = secret, onLongClick = {}, now = { PREVIEW_SENT_AT })
        PlatformNoticeSecretCard(content = content, secret = secret, onLongClick = {}, isInitiallyShown = true, now = { PREVIEW_SENT_AT })
        PlatformNoticeSecretCard(content = content, secret = secret, onLongClick = {}, now = { secret.expiresAt })
    }
}

/** Namesakes on the reader's server, then on another one, and a name nobody else has. */
@Composable
private fun NamesakesColumn() {
    val members = persistentListOf(
        aRoomMember(UserId("@lea:server.org"), "Léa", isNameAmbiguous = true),
        aRoomMember(UserId("@arnaud.coutin:server.org"), "Arnaud", isNameAmbiguous = true),
        aRoomMember(UserId("@lea:other.org"), "Léa", isNameAmbiguous = true),
        aRoomMember(UserId("@zoe:server.org"), "Zoé"),
    )
    val config = LocalTimelineEventRendererConfig.current.copy(currentUserId = UserId("@me:server.org"))
    CompositionLocalProvider(LocalTimelineEventRendererConfig provides config) {
        Column {
            members.forEach { CardsColumn(PlatformNoticeCards(kinds = listOf(Kind.MessageFailed), personId = it.userId.value), members) }
        }
    }
}

@Composable
private fun CardsColumn(state: PlatformNoticeCards, members: ImmutableList<RoomMember> = aRoomMemberList()) {
    ProvideRoomMemberProfiles(members = members) {
        Column {
            state.kinds.forEach { kind ->
                ATimelineItemEventRow(
                    event = aTimelineItemEvent(
                        senderDisplayName = "Kimi",
                        content = aTimelineItemNoticeContent().copy(platformNotice = aPlatformNoticeContent(kind, state.personId)),
                        timelineItemReactions = aTimelineItemReactions(count = 0),
                    ),
                )
            }
        }
    }
}

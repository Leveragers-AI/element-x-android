/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.HeldReason
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.Kind
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomMember
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Leveragers: who reads a platform card. */
@Immutable
sealed interface PlatformNoticeReader {
    /** The reader is the person the message is about. */
    data object PersonConcerned : PlatformNoticeReader

    /** The message is about someone else, without a [name] when they aren't in the room. */
    data class Other(val name: String?) : PlatformNoticeReader

    companion object {
        /** [member] is the person with the Matrix ID [personId], when they are in the room. */
        fun from(personId: String?, currentUserId: UserId?, member: RoomMember?): PlatformNoticeReader = when {
            personId == null || personId == currentUserId?.value -> PersonConcerned
            else -> Other(name = member?.takeUnless { it.displayName.isNullOrBlank() || it.displayName == personId }?.nameFor(currentUserId))
        }

        /** "Léa (@lea)" for a namesake on the reader's server, the whole user ID otherwise as "@lea" may exist on both. */
        private fun RoomMember.nameFor(currentUserId: UserId?): String =
            if (isNameAmbiguous && userId.domainName == currentUserId?.domainName) {
                "$displayName (${userId.value.substringBefore(":")})"
            } else {
                disambiguatedDisplayName
            }
    }
}

/**
 * Leveragers: what a platform card says, to the person it's about or to the other people of the room.
 * Same texts as `PlatformNoticeWording.swift` in the iOS app.
 */
data class PlatformNoticeWording(
    /** Where the message comes from, above what it's about, with the names emphasized. */
    val context: AnnotatedString? = null,
    val title: String,
    /** The address of the account the message is about, on its own line. */
    val account: String? = null,
    val detail: String? = null,
    val action: Action? = null,
) {
    data class Action(val label: String, val url: String)

    /** The card as TalkBack reads it, its button apart. */
    val spokenText: String
        get() = listOfNotNull(context?.text, title, account, detail).joinToString(". ") { it.removeSuffix(".") }

    companion object {
        fun create(content: PlatformNoticeContent, reader: PlatformNoticeReader, resources: Resources, nameStyle: SpanStyle): PlatformNoticeWording {
            val writer = PlatformNoticeWriter(content, resources, nameStyle)
            return when (reader) {
                PlatformNoticeReader.PersonConcerned -> writer.forPersonConcerned()
                is PlatformNoticeReader.Other -> writer.forOthers(reader.name)
            }
        }
    }
}

private class PlatformNoticeWriter(
    private val content: PlatformNoticeContent,
    private val resources: Resources,
    private val nameStyle: SpanStyle,
) {
    private val agent = content.agentName ?: text(R.string.platform_notice_your_agent)

    fun forPersonConcerned(): PlatformNoticeWording = when (val kind = content.notice.kind) {
        is Kind.AppShared -> PlatformNoticeWording(
            context = emphasizing(kind.by) { text(R.string.platform_notice_app_shared, it) },
            title = kind.title,
            detail = kind.description,
            action = action(R.string.platform_notice_app_open, kind.url),
        )
        is Kind.SkillShared -> PlatformNoticeWording(
            context = emphasizing(kind.by) { text(R.string.platform_notice_skill_shared, it) },
            title = kind.title,
            detail = text(R.string.platform_notice_skill_detail),
            action = action(R.string.platform_notice_skill_open, kind.url),
        )
        is Kind.KeyRequest -> PlatformNoticeWording(
            context = emphasizing(kind.service) { text(R.string.platform_notice_key_request, it, agent) },
            title = text(R.string.platform_notice_key_title, kind.service),
            detail = kind.minutes?.let { text(R.string.platform_notice_key_detail_minutes, it.toString()) } ?: text(R.string.platform_notice_key_detail),
            action = action(R.string.platform_notice_key_add, kind.url),
        )
        is Kind.ConnectRequest -> PlatformNoticeWording(
            context = emphasizing(kind.service) { text(R.string.platform_notice_connect_request, it, agent) },
            title = text(R.string.platform_notice_connect_title, kind.service),
            detail = kind.minutes?.let { text(R.string.platform_notice_connect_detail_minutes, it.toString()) },
            action = action(R.string.platform_notice_connect, kind.url),
        )
        is Kind.IntegrationBroken -> PlatformNoticeWording(
            title = text(R.string.platform_notice_integration_broken, kind.service),
            account = kind.account,
            detail = text(R.string.platform_notice_integration_broken_detail),
            action = action(R.string.platform_notice_reconnect, kind.url),
        )
        is Kind.ClaudeLogin -> PlatformNoticeWording(
            title = text(R.string.platform_notice_claude_login),
            detail = text(R.string.platform_notice_claude_login_detail),
            action = action(R.string.platform_notice_reconnect, kind.url),
        )
        Kind.ClaudeRestored -> PlatformNoticeWording(
            title = text(R.string.platform_notice_claude_restored),
            detail = text(R.string.platform_notice_claude_restored_detail),
        )
        is Kind.UsageLimit -> PlatformNoticeWording(
            title = text(R.string.platform_notice_usage_limit),
            detail = sentences(
                reset(kind, onSameDay = R.string.platform_notice_usage_limit_time, onOtherDay = R.string.platform_notice_usage_limit_date),
                if (kind.willResume) text(R.string.platform_notice_usage_limit_resume, agent) else null,
            ),
        )
        Kind.UsageRestored -> PlatformNoticeWording(
            title = text(R.string.platform_notice_usage_restored, agent),
            detail = text(R.string.platform_notice_usage_restored_detail),
        )
        is Kind.MessageHeld -> when (kind.reason) {
            HeldReason.Limit -> PlatformNoticeWording(
                title = text(R.string.platform_notice_message_held),
                detail = text(R.string.platform_notice_message_held_limit),
            )
            HeldReason.ClaudeLogin -> PlatformNoticeWording(
                title = text(R.string.platform_notice_message_held),
                detail = text(R.string.platform_notice_message_held_claude),
                action = kind.url?.let { action(R.string.platform_notice_reconnect, it) },
            )
        }
        Kind.MessageUnread -> PlatformNoticeWording(
            title = text(R.string.platform_notice_message_unread, agent),
            detail = text(R.string.platform_notice_message_unread_detail),
        )
        Kind.MessageFailed -> PlatformNoticeWording(
            title = text(R.string.platform_notice_message_failed),
            detail = text(R.string.platform_notice_message_failed_detail),
        )
        is Kind.Secret -> PlatformNoticeWording(title = kind.title)
    }

    /** What happened to whom, with nothing to do and without the account, which is the person's own address. */
    fun forOthers(person: String?): PlatformNoticeWording {
        val name = person ?: text(R.string.platform_notice_a_member)
        val whose = possessive(person)

        // "a member" may open the sentence, a name is kept as its owner writes it.
        fun opening(title: String) = if (person == null) title.replaceFirstChar { it.titlecase() } else title

        return when (val kind = content.notice.kind) {
            is Kind.AppShared -> PlatformNoticeWording(
                context = emphasizing(kind.by) { text(R.string.platform_notice_app_shared_member, it, name) },
                title = kind.title,
                detail = kind.description,
            )
            is Kind.SkillShared -> PlatformNoticeWording(
                context = emphasizing(kind.by) { text(R.string.platform_notice_skill_shared_member, it, name) },
                title = kind.title,
            )
            is Kind.KeyRequest -> PlatformNoticeWording(title = text(R.string.platform_notice_key_request_member, agent, whose, kind.service))
            is Kind.ConnectRequest -> PlatformNoticeWording(title = text(R.string.platform_notice_connect_request_member, agent, whose, kind.service))
            is Kind.IntegrationBroken -> PlatformNoticeWording(
                title = opening(text(R.string.platform_notice_integration_broken_member, whose, kind.service)),
                detail = text(R.string.platform_notice_integration_broken_member_detail),
            )
            is Kind.ClaudeLogin -> PlatformNoticeWording(
                title = opening(text(R.string.platform_notice_claude_login_member, whose)),
                detail = text(R.string.platform_notice_claude_login_member_detail),
            )
            Kind.ClaudeRestored -> PlatformNoticeWording(
                title = opening(text(R.string.platform_notice_claude_restored_member, whose)),
                detail = text(R.string.platform_notice_claude_restored_member_detail),
            )
            is Kind.UsageLimit -> PlatformNoticeWording(
                title = opening(text(R.string.platform_notice_usage_limit_member, name)),
                detail = sentences(
                    reset(kind, onSameDay = R.string.platform_notice_usage_limit_member_time, onOtherDay = R.string.platform_notice_usage_limit_member_date),
                    if (kind.willResume) text(R.string.platform_notice_usage_limit_member_resume, agent) else null,
                ),
            )
            Kind.UsageRestored -> PlatformNoticeWording(
                title = text(R.string.platform_notice_usage_restored_member, agent, name),
                detail = text(R.string.platform_notice_usage_restored_member_detail),
            )
            is Kind.MessageHeld -> PlatformNoticeWording(
                title = opening(text(R.string.platform_notice_message_held_member, whose)),
                detail = when (kind.reason) {
                    HeldReason.Limit -> text(R.string.platform_notice_message_held_member_limit)
                    HeldReason.ClaudeLogin -> text(R.string.platform_notice_message_held_member_claude)
                },
            )
            Kind.MessageUnread -> PlatformNoticeWording(title = text(R.string.platform_notice_message_unread_member, agent, whose))
            Kind.MessageFailed -> PlatformNoticeWording(title = opening(text(R.string.platform_notice_message_failed_member, whose)))
            is Kind.Secret -> PlatformNoticeWording(title = kind.title)
        }
    }

    private fun text(@StringRes id: Int, vararg args: String): String = resources.getString(id, *args)

    private fun action(@StringRes label: Int, url: String) = PlatformNoticeWording.Action(label = text(label), url = url)

    /** "de Léa", "d'Arnaud", "d'un membre" in French; "Léa's", "a member's" in English. */
    private fun possessive(person: String?): String = when {
        person == null -> text(R.string.platform_notice_of_member)
        elidedName.containsMatchIn(person.withoutDiacritics()) -> text(R.string.platform_notice_of_name_vowel, person)
        else -> text(R.string.platform_notice_of_name, person)
    }

    private fun emphasizing(name: String, sentence: (String) -> String): AnnotatedString = buildAnnotatedString {
        // Marks the place of the name in the translated sentence, whatever the name contains.
        val text = sentence(NAME_MARKER)
        append(text.substringBefore(NAME_MARKER))
        withStyle(nameStyle) { append(name) }
        append(text.substringAfter(NAME_MARKER))
    }

    /** When the limit resets, with the day when it isn't the one of the message. */
    private fun reset(limit: Kind.UsageLimit, @StringRes onSameDay: Int, @StringRes onOtherDay: Int): String? {
        val time = content.resetTime ?: return null
        val resetDay = limit.resetsAt?.toLocalDate() ?: return null
        if (resetDay == content.sentAt.toLocalDate()) return text(onSameDay, time)
        val locale = resources.configuration.locales[0]
        val dayFormatter = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMd"), locale)
        return text(onOtherDay, dayFormatter.format(resetDay), time)
    }

    private fun Long.toLocalDate() = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun sentences(vararg parts: String?): String? = parts.filterNotNull().joinToString(" ").takeIf { it.isNotEmpty() }

    private companion object {
        const val NAME_MARKER = "\uFFFC"
        val elidedName = Regex("^([aeiouhœæ]|y[^aeiou])", RegexOption.IGNORE_CASE)
    }
}

private val diacritics = Regex("\\p{Mn}+")

internal fun String.withoutDiacritics(): String = Normalizer.normalize(this, Normalizer.Form.NFD).replace(diacritics, "")

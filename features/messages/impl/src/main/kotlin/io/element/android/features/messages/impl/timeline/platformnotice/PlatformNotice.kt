/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import androidx.compose.runtime.Immutable
import io.element.android.libraries.core.data.tryOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI
import kotlin.math.ceil

/**
 * Leveragers: the facts the platform attaches to a message it posts in a conversation (an app someone shares, a key to
 * add, a usage limit...), next to the `body` which keeps the whole text. The app draws them as a card.
 *
 * Same format and same checks as `PlatformNotice.swift` in the iOS app and `platformNotice.ts` on Element Web.
 */
data class PlatformNotice(
    val kind: Kind,
    /** The Matrix ID of the person the message is about, in a room several people share. `null` when it's the reader. */
    val personId: String? = null,
) {
    @Immutable
    sealed interface Kind {
        data class AppShared(val by: String, val app: String, val title: String, val description: String?, val url: String) : Kind
        data class SkillShared(val by: String, val title: String, val url: String) : Kind
        data class KeyRequest(val service: String, val minutes: Int?, val url: String) : Kind
        data class ConnectRequest(val service: String, val minutes: Int?, val url: String) : Kind
        data class IntegrationBroken(val service: String, val account: String?, val url: String) : Kind
        data class ClaudeLogin(val url: String) : Kind
        data object ClaudeRestored : Kind
        data class UsageLimit(val resetsAt: Long?, val willResume: Boolean) : Kind
        data object UsageRestored : Kind
        data class MessageHeld(val reason: HeldReason, val url: String?) : Kind
        data object MessageUnread : Kind
        data object MessageFailed : Kind

        /** A secret an agent shows for a while, its [value] kept exactly as it was sent. */
        data class Secret(val title: String, val value: String, val expiresAt: Long) : Kind {
            /** The value stays out of the logs. */
            override fun toString(): String = "Secret(title=$title, value=***, expiresAt=$expiresAt)"
        }
    }

    enum class HeldReason {
        Limit,
        ClaudeLogin,
    }

    companion object {
        private const val CONTENT_KEY = "com.leveragers.notice"
        private const val PLATFORM_DOMAIN = "leveragers.com"

        /** Anyone can publish an app there: only the card of a shared app leads to it. */
        private const val APPS_DOMAIN = "leveragers.app"

        /** The last millisecond of the year 9999, a later date isn't one. */
        private const val MAX_TIMESTAMP = 253_402_300_799_999.0

        private const val MAX_SECRET_TITLE_LENGTH = 120
        private const val MAX_SECRET_VALUE_LENGTH = 4096

        /** The facts in an event's JSON, or `null` when it has none, or not all of them: the message then shows as its text. */
        fun fromEventJson(eventJson: String?): PlatformNotice? {
            // Runs for every text message, most of them stop here.
            if (eventJson == null || !eventJson.contains(CONTENT_KEY)) return null
            val event = tryOrNull { Json.parseToJsonElement(eventJson) } as? JsonObject
            val content = event?.get("content") as? JsonObject ?: return null
            val facts = (content["m.new_content"] as? JsonObject ?: content)[CONTENT_KEY] as? JsonObject ?: return null
            val personId = facts["for"].text()
            // Saying "you" to the wrong person is worse than showing the text.
            if ("for" in facts && personId == null) return null
            return facts.kind()?.let { PlatformNotice(kind = it, personId = personId) }
        }

        private fun JsonObject.kind(): Kind? {
            val by = get("by").text()
            val title = get("title").text()
            val service = get("service").text()
            val kind = get("kind").string()
            val url = get("url").trustedUrl(if (kind == "app_shared") listOf(PLATFORM_DOMAIN, APPS_DOMAIN) else listOf(PLATFORM_DOMAIN))
            val minutes = get("minutes").positiveNumber()?.let(::ceil)?.takeIf { it <= Int.MAX_VALUE }?.toInt()
            return when (kind) {
                "app_shared" -> Kind.AppShared(
                    by = by ?: return null,
                    app = get("app").text() ?: title ?: return null,
                    title = title ?: return null,
                    description = get("description").text(),
                    url = url ?: return null,
                )
                "skill_shared" -> Kind.SkillShared(by = by ?: return null, title = title ?: return null, url = url ?: return null)
                "key_request" -> Kind.KeyRequest(service = service ?: return null, minutes = minutes, url = url ?: return null)
                "connect_request" -> Kind.ConnectRequest(service = service ?: return null, minutes = minutes, url = url ?: return null)
                "integration_broken" -> Kind.IntegrationBroken(
                    service = service ?: return null,
                    account = get("account").text(),
                    url = url ?: return null,
                )
                "claude_login" -> Kind.ClaudeLogin(url = url ?: return null)
                "claude_restored" -> Kind.ClaudeRestored
                "usage_limit" -> Kind.UsageLimit(
                    resetsAt = get("resets_at").positiveNumber()?.takeIf { it <= MAX_TIMESTAMP }?.toLong(),
                    willResume = get("will_resume").isTrue(),
                )
                "usage_restored" -> Kind.UsageRestored
                "message_held" -> Kind.MessageHeld(
                    reason = when (get("reason").text()) {
                        "limit" -> HeldReason.Limit
                        "claude_login" -> HeldReason.ClaudeLogin
                        else -> return null
                    },
                    // The address is optional, but one which isn't ours is refused like elsewhere.
                    url = if ("url" in this) url ?: return null else null,
                )
                "message_unread" -> Kind.MessageUnread
                "message_failed" -> Kind.MessageFailed
                "secret" -> Kind.Secret(
                    title = title?.takeIf { it.length <= MAX_SECRET_TITLE_LENGTH } ?: return null,
                    // Not trimmed like the other texts: its spaces and line breaks are part of it.
                    value = get("value").string()?.takeIf { it.length in 1..MAX_SECRET_VALUE_LENGTH } ?: return null,
                    expiresAt = get("expires_at").positiveNumber()?.takeIf { it <= MAX_TIMESTAMP && it % 1 == 0.0 }?.toLong() ?: return null,
                )
                else -> null
            }
        }

        /** A card looks like it comes from the platform: its button only ever leads to ours. */
        private fun JsonElement?.trustedUrl(domains: List<String>): String? {
            val url = string() ?: return null
            // Browsers read a backslash as a slash, which would change the host.
            if (url.any { it == '\\' || it.isWhitespace() }) return null
            val uri = tryOrNull { URI(url) } ?: return null
            val host = uri.host?.lowercase() ?: return null
            return url.takeIf {
                uri.scheme.equals("https", ignoreCase = true) &&
                    uri.rawUserInfo == null &&
                    domains.any { host == it || host.endsWith(".$it") }
            }
        }

        private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

        private fun JsonElement?.text(): String? = string()?.trim()?.takeIf { it.isNotEmpty() }

        private fun JsonElement?.positiveNumber(): Double? {
            return (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
        }

        private fun JsonElement?.isTrue(): Boolean = this is JsonPrimitive && !isString && content == "true"
    }
}

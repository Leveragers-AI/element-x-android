/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.features.messages.impl.timeline.model.event.aTimelineItemNoticeContent
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.HeldReason
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.Kind
import org.junit.Test

/** Leveragers: the cases of `platformNotice.test.ts` on Element Web and of `PlatformNoticeTests` in the iOS app. */
class PlatformNoticeTest {
    private val app = """"kind":"app_shared","by":"Léa","app":"ventes","title":"Ventes""""

    @Test
    fun `the facts of a shared app are read, a blank description is none and its name defaults to its title`() {
        val expected = Kind.AppShared(by = "Léa", app = "ventes", title = "Ventes", description = null, url = URL)
        assertThat(notice("""$app,"url":"$URL","v":1,"description":" """")).isEqualTo(PlatformNotice(expected))
        assertThat(notice(""""kind":"app_shared","by":"Léa","app":"","title":"Ventes","url":"$URL"""")?.kind).isEqualTo(expected.copy(app = "Ventes"))
        assertThat(notice("""$app,"url":"$URL","description":"Le mois"""")?.kind).isEqualTo(expected.copy(description = "Le mois"))
    }

    @Test
    fun `some cards need nothing more than their kind`() {
        assertThat(notice(""""kind":"claude_restored"""")).isEqualTo(PlatformNotice(Kind.ClaudeRestored))
        assertThat(notice(""""kind":"usage_restored"""")).isEqualTo(PlatformNotice(Kind.UsageRestored))
        assertThat(notice(""""kind":"message_unread"""")).isEqualTo(PlatformNotice(Kind.MessageUnread))
        assertThat(notice(""""kind":"message_failed"""")).isEqualTo(PlatformNotice(Kind.MessageFailed))
    }

    @Test
    fun `the person a message is about is read on any card, and the text shows when it can't be`() {
        assertThat(notice(""""kind":"message_failed","for":"@lea:example.org"""")).isEqualTo(PlatformNotice(Kind.MessageFailed, "@lea:example.org"))
        assertThat(notice("""$app,"url":"$URL","for":"@lea:example.org"""")?.personId).isEqualTo("@lea:example.org")
        listOf("12", "\"\"", "\" \"", "null", "{}", "[\"@lea:example.org\"]").forEach {
            assertWithMessage(it).that(notice(""""kind":"message_failed","for":$it""")).isNull()
        }
    }

    @Test
    fun `a message without facts, or with missing ones, is left to its text`() {
        assertThat(PlatformNotice.fromEventJson(null)).isNull()
        assertThat(PlatformNotice.fromEventJson("com.leveragers.notice, not JSON {")).isNull()
        assertThat(PlatformNotice.fromEventJson("""["com.leveragers.notice"]""")).isNull()
        assertThat(PlatformNotice.fromEventJson("""{"content":{"msgtype":"m.text","body":"com.leveragers.notice"}}""")).isNull()
        assertThat(PlatformNotice.fromEventJson("""{"content":{"com.leveragers.notice":"app_shared"}}""")).isNull()
        listOf(
            """"kind":"something_new"""",
            """"by":"Léa"""",
            """"kind":"app_shared","by":"","title":"Ventes","url":"$URL"""",
            """"kind":"app_shared","by":"Léa","title":12,"url":"$URL"""",
            """"kind":"skill_shared","by":"Léa","url":"$PAGE_URL"""",
            """"kind":"key_request","url":"$PAGE_URL"""",
            """"kind":"connect_request","url":"$PAGE_URL"""",
            """"kind":"integration_broken","service":" ","url":"$PAGE_URL"""",
            """"kind":"message_held"""",
            """"kind":"message_held","reason":"mood"""",
        ).forEach { assertWithMessage(it).that(notice(it)).isNull() }
    }

    @Test
    fun `no card is drawn whose button would lead elsewhere than to us`() {
        val facts = listOf(
            app,
            """"kind":"skill_shared","by":"Léa","title":"relances"""",
            """"kind":"key_request","service":"Axonaut"""",
            """"kind":"connect_request","service":"Gmail"""",
            """"kind":"integration_broken","service":"Gmail"""",
            """"kind":"claude_login"""",
        )
        val untrusted = listOf(
            "http://ventes-lea.leveragers.app",
            "https://leveragers.app.example.org",
            "https://leveragers.com.exemple.fr",
            "https://fauxleveragers.com",
            "https://leveragers.com@example.org",
            """https://example.org\\@leveragers.com""",
            """https://leveragers.com\\x""",
            "https://user:pass@app.leveragers.com",
            "https://user@app.leveragers.com",
            "https://@app.leveragers.com",
            " https://app.leveragers.com",
            "https://app.leveragers.com/a b",
            """https://app.leveragers.com/\n""",
            "https://example.org#.leveragers.com",
            "https://example.org?.leveragers.com",
            "https:app.leveragers.com",
            "javascript:alert(1)",
            "/agents",
            "",
        )
        facts.forEach { fact ->
            listOf(PAGE_URL, "https://leveragers.com", "HTTPS://App.Leveragers.com/x?y=1#z").forEach {
                assertWithMessage("$fact $it").that(notice("""$fact,"url":"$it"""")).isNotNull()
            }
            untrusted.forEach { assertWithMessage("$fact $it").that(notice("""$fact,"url":"$it"""")).isNull() }
            assertWithMessage(fact).that(notice(fact)).isNull()
            assertWithMessage(fact).that(notice("""$fact,"url":12""")).isNull()
        }
    }

    @Test
    fun `only the card of a shared app leads to an app, which anyone can publish`() {
        assertThat(notice("""$app,"url":"$URL"""")).isNotNull()
        listOf(
            """"kind":"skill_shared","by":"Léa","title":"relances"""",
            """"kind":"key_request","service":"Axonaut"""",
            """"kind":"connect_request","service":"Gmail"""",
            """"kind":"integration_broken","service":"Gmail"""",
            """"kind":"claude_login"""",
            """"kind":"message_held","reason":"claude_login"""",
        ).forEach {
            assertWithMessage(it).that(notice("""$it,"url":"$PAGE_URL"""")).isNotNull()
            assertWithMessage(it).that(notice("""$it,"url":"$URL"""")).isNull()
        }
    }

    @Test
    fun `a held message needs no address, but refuses one that isn't ours`() {
        assertThat(notice(""""kind":"message_held","reason":"limit"""")?.kind).isEqualTo(Kind.MessageHeld(HeldReason.Limit, null))
        assertThat(notice(""""kind":"message_held","reason":"claude_login"""")?.kind).isEqualTo(Kind.MessageHeld(HeldReason.ClaudeLogin, null))
        assertThat(notice(""""kind":"message_held","reason":"claude_login","url":"$PAGE_URL"""")?.kind).isEqualTo(Kind.MessageHeld(HeldReason.ClaudeLogin, PAGE_URL))
        assertThat(notice(""""kind":"message_held","reason":"claude_login","url":"https://example.org"""")).isNull()
        assertThat(notice(""""kind":"message_held","reason":"limit","url":null""")).isNull()
    }

    @Test
    fun `minutes and reset times are positive numbers, not quoted ones`() {
        fun minutes(value: String) = (notice(""""kind":"key_request","service":"Axonaut","url":"$PAGE_URL","minutes":$value""")?.kind as Kind.KeyRequest).minutes
        assertThat(minutes("15")).isEqualTo(15)
        assertThat(minutes("14.5")).isEqualTo(15)
        listOf("\"15\"", "0", "-3", "true", "null", "1e99").forEach { assertWithMessage(it).that(minutes(it)).isNull() }

        fun limit(facts: String) = notice(""""kind":"usage_limit"$facts""")?.kind
        assertThat(limit(""","resets_at":1000,"will_resume":true""")).isEqualTo(Kind.UsageLimit(resetsAt = 1000, willResume = true))
        assertThat(limit("")).isEqualTo(Kind.UsageLimit(resetsAt = null, willResume = false))
        assertThat(limit(""","resets_at":"1000","will_resume":"true"""")).isEqualTo(Kind.UsageLimit(resetsAt = null, willResume = false))
        assertThat(limit(""","resets_at":1e300,"will_resume":1""")).isEqualTo(Kind.UsageLimit(resetsAt = null, willResume = false))
    }

    @Test
    fun `the value of a secret is kept as it is, its title is trimmed`() {
        assertThat(notice(""""kind":"secret","v":1,"title":" Clé de Renaud ","value":"  a b\n\tc \n","expires_at":1798550640000"""))
            .isEqualTo(PlatformNotice(Kind.Secret(title = "Clé de Renaud", value = "  a b\n\tc \n", expiresAt = 1_798_550_640_000)))
        assertThat(secret(value = "\" \"")?.value).isEqualTo(" ")
        assertThat(secret(value = "\"${"x".repeat(4096)}\"")?.value).hasLength(4096)
        assertThat(secret(title = "\"${"x".repeat(120)}\"")?.title).hasLength(120)
    }

    @Test
    fun `a secret without all its facts is left to its text`() {
        assertThat(secret()).isNotNull()
        listOf(null, "null", "12", "\"\"", "\" \"", "\"${"x".repeat(121)}\"").forEach { assertWithMessage(it).that(secret(title = it)).isNull() }
        listOf(null, "null", "12", "\"\"", "[\"x\"]", "\"${"x".repeat(4097)}\"").forEach { assertWithMessage(it).that(secret(value = it)).isNull() }
        listOf(null, "null", "\"1798550640000\"", "0", "-1", "1.5", "1e300", "true").forEach { assertWithMessage(it).that(secret(expiresAt = it)).isNull() }
    }

    @Test
    fun `the value of a secret is never printed`() {
        val kind = Kind.Secret(title = "Clé de Renaud", value = "not-to-be-logged", expiresAt = 1000)
        val content = aPlatformNoticeContent(kind)
        listOf(kind, content.notice, content, aTimelineItemNoticeContent().copy(platformNotice = content)).forEach {
            assertThat(it.toString()).contains("Clé de Renaud")
            assertThat(it.toString()).doesNotContain("not-to-be-logged")
        }
    }

    private fun secret(title: String? = "\"Clé\"", value: String? = "\"x\"", expiresAt: String? = "1000"): Kind.Secret? {
        val facts = listOf("kind" to "\"secret\"", "title" to title, "value" to value, "expires_at" to expiresAt)
        return notice(facts.filter { it.second != null }.joinToString(",") { (key, fact) -> "\"$key\":$fact" })?.kind as Kind.Secret?
    }

    @Test
    fun `the facts of an edited message are those of its new content`() {
        val edit = """{"content":{"body":"* text","m.new_content":{"body":"text","com.leveragers.notice":{"kind":"usage_restored"}}}}"""
        assertThat(PlatformNotice.fromEventJson(edit)?.kind).isEqualTo(Kind.UsageRestored)
        val editWithoutFacts = """{"content":{"com.leveragers.notice":{"kind":"usage_restored"},"m.new_content":{"body":"text"}}}"""
        assertThat(PlatformNotice.fromEventJson(editWithoutFacts)).isNull()
    }

    private fun notice(facts: String) = PlatformNotice.fromEventJson("""{"content":{"msgtype":"m.notice","body":"text","com.leveragers.notice":{$facts}}}""")

    private companion object {
        const val URL = "https://ventes-lea.leveragers.app"
        const val PAGE_URL = "https://app.leveragers.com/x"
    }
}

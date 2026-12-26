/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.util.Locale

private const val A_MAIN_AGENT = """{"name":"main","label":"Nagomi","mxid":"@camille.main:example.org"}"""
private const val AN_AGENT = """{"name":"hibiki","label":"Hibiki","mxid":"@camille.hibiki:example.org","description":"Site web"}"""

class RoomAgentFormatTest : RobolectricTest() {
    private val me = UserId("@camille:example.org")

    @Test
    fun `the main agent comes first, the others by their label whatever the order of the server`() {
        val labels = listOf("Veille", "écriture", "Agent 10", "Finance", "Agent 2", "Dev")
        val others = labels.mapIndexed { index, label -> """{"name":"a$index","label":"$label","mxid":"@camille.a$index:example.org"}""" }
        for (locale in listOf(Locale.FRENCH, Locale.ENGLISH)) {
            val offer = RoomAgentFormat.parseOffer(anOfferEvent(agents = others + A_MAIN_AGENT), me, locale = locale)!!
            assertThat(offer.agents.map { it.label })
                .containsExactly("Nagomi", "Agent 2", "Agent 10", "Dev", "écriture", "Finance", "Veille")
                .inOrder()
            assertThat(offer.main).isEqualTo(offer.agents.first())
        }
    }

    @Test
    fun `the details of the agents are read`() {
        val avatarUrls = RoomAgentFormat.parseAvatarUrls(
            """{"joined":{"@camille.hibiki:example.org":{"avatar_url":"mxc://example.org/hibiki"},"@camille.main:example.org":{"avatar_url":null}}}"""
        )
        val offer = RoomAgentFormat.parseOffer(anOfferEvent(), me, avatarUrls)!!
        assertThat(offer.canCreate).isTrue()
        assertThat(offer.main.isMain).isTrue()
        assertThat(offer.main.avatarUrl).isNull()
        assertThat(offer.agents[1].description).isEqualTo("Site web")
        assertThat(offer.agents[1].avatarUrl).isEqualTo("mxc://example.org/hibiki")
        assertThat(RoomAgentFormat.parseOffer(anOfferEvent(create = "false"), me)!!.canCreate).isFalse()
    }

    @Test
    fun `an account with a longer name has the same main agent`() {
        val longer = UserId("@camille.martin:example.org")
        assertThat(RoomAgentFormat.parseOffer(anOfferEvent(users = """["@camille.martin:example.org"]"""), longer)).isNotNull()
        val other = UserId("@camilleb:example.org")
        assertThat(RoomAgentFormat.parseOffer(anOfferEvent(users = """["@camilleb:example.org"]"""), other)).isNull()
    }

    @Test
    fun `an invalid list is ignored`() {
        val invalid = listOf(
            anOfferEvent(sender = "@camille.hibiki:example.org"),
            anOfferEvent(sender = "@camille.main:other.org"),
            anOfferEvent(sender = "@lea.main:example.org"),
            anOfferEvent(version = "2"),
            anOfferEvent(version = "\"1\""),
            anOfferEvent(users = """["@lea:example.org"]"""),
            anOfferEvent(users = "\"@camille:example.org\""),
            anOfferEvent(agents = listOf(AN_AGENT)),
            """{"sender":"@camille.main:example.org","content":{}}""",
            """{"sender":"@camille.main:example.org","content":{"v":1,"users":["@camille:example.org"],"agents":"hibiki"}}""",
            "[]",
            "not json",
        )
        for (event in invalid) assertThat(RoomAgentFormat.parseOffer(event, me)).isNull()
    }

    @Test
    fun `incomplete and repeated entries are skipped, an entry without label shows its name`() {
        val agents = listOf(
            "null",
            "3",
            """{"name":"x"}""",
            """{"mxid":"@y:example.org"}""",
            """{"name":"bad","mxid":"nobody"}""",
            A_MAIN_AGENT,
            """{"name":"main","label":"Copie","mxid":"@camille.copie:example.org"}""",
            """{"name":"dev","mxid":"@camille.dev:example.org"}""",
        )
        assertThat(RoomAgentFormat.parseOffer(anOfferEvent(agents = agents), me)!!.agents.map { it.label }).containsExactly("Nagomi", "dev").inOrder()
    }

    @Test
    fun `the choice is written in the format of the other apps`() {
        fun content(choice: AgentChoice) = RoomAgentFormat.spaceChildContent("example.org", choice)
        assertJson(
            content(AgentChoice.Existing("hibiki")),
            """{"via":["example.org"],"suggested":false,"com.leveragers.agent":{"v":1,"name":"hibiki"}}""",
        )
        assertJson(content(AgentChoice.New()), """{"via":["example.org"],"suggested":false,"com.leveragers.agent":{"v":1,"new":true}}""")
        assertJson(
            content(AgentChoice.New(isUnnamed = true)),
            """{"via":["example.org"],"suggested":false,"com.leveragers.agent":{"v":1,"new":true,"unnamed":true}}""",
        )
        assertJson(RoomAgentFormat.spaceParentContent("example.org"), """{"via":["example.org"],"canonical":true}""")
    }

    @Test
    fun `asking again keeps the rest of the event and dates the request`() {
        val event = """{"content":{"via":["example.org"],"order":"b","com.leveragers.agent":{"v":1,"new":true,"unnamed":true}}}"""
        assertJson(
            RoomAgentFormat.askAgainContent(event, AgentChoice.New(), at = 42)!!,
            """{"via":["example.org"],"order":"b","com.leveragers.agent":{"v":1,"new":true,"unnamed":true,"at":42}}""",
        )
        assertJson(
            RoomAgentFormat.askAgainContent(event, AgentChoice.Existing("main"), at = 42)!!,
            """{"via":["example.org"],"order":"b","com.leveragers.agent":{"v":1,"name":"main","at":42}}""",
        )
    }

    @Test
    fun `only the choice written by the person is read`() {
        fun event(asked: String, sender: String = me.value) =
            """{"sender":"$sender","origin_server_ts":7,"content":{"via":["example.org"],"com.leveragers.agent":$asked}}"""
        assertThat(RoomAgentFormat.parseChoice(event("""{"v":1,"name":"hibiki"}"""), me)).isEqualTo(ReadChoice(AgentChoice.Existing("hibiki"), 7))
        assertThat(RoomAgentFormat.parseChoice(event("""{"v":1,"new":true,"unnamed":true}"""), me)).isEqualTo(ReadChoice(AgentChoice.New(true), 7))
        assertThat(RoomAgentFormat.parseChoice(event("""{"v":1,"name":"hibiki"}""", sender = "@camille.main:example.org"), me)).isNull()
        assertThat(RoomAgentFormat.parseChoice(event("""{"v":1}"""), me)).isNull()
        assertThat(RoomAgentFormat.parseChoice("""{"sender":"$me","origin_server_ts":7,"content":{"via":["example.org"]}}""", me)).isNull()
    }

    private fun assertJson(actual: String, expected: String) = assertThat(Json.parseToJsonElement(actual)).isEqualTo(Json.parseToJsonElement(expected))
}

internal fun anOfferEvent(
    sender: String = "@camille.main:example.org",
    version: String = "1",
    users: String = """["@camille:example.org"]""",
    create: String = "true",
    agents: List<String> = listOf(AN_AGENT, A_MAIN_AGENT),
) = """{"sender":"$sender","content":{"v":$version,"users":$users,"create":$create,"agents":[${agents.joinToString()}]}}"""

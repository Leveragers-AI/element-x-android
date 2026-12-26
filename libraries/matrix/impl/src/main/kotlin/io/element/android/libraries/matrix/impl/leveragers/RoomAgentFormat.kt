/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import io.element.android.libraries.matrix.api.core.MatrixPatterns
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.AgentOffer
import io.element.android.libraries.matrix.api.leveragers.SpaceAgent
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.Locale

/** The choice read from the event that puts a room in a space. */
internal data class ReadChoice(val choice: AgentChoice, val sentAt: Long)

/**
 * Leveragers: the two formats shared with Element Web (`roomAgent.ts`) and the iOS app. Never change them here alone.
 */
internal object RoomAgentFormat {
    /** State of the person's space, empty state key: the agents that can be chosen. */
    const val AGENTS_EVENT_TYPE = "com.leveragers.agents"
    const val SPACE_CHILD_EVENT_TYPE = "m.space.child"
    const val SPACE_PARENT_EVENT_TYPE = "m.space.parent"

    /** Key of the `m.space.child` content: who the person asked for. */
    private const val CHOICE_KEY = "com.leveragers.agent"
    private const val VERSION = 1L
    private val mainAgentRegex = Regex("^(@[^:]+)\\.main(:.+)$")

    /**
     * The agents listed for [me], or `null` if the list isn't valid. [eventJson] is the whole `com.leveragers.agents` event:
     * only the main agent of the person may write it.
     */
    fun parseOffer(
        eventJson: String,
        me: UserId,
        avatarUrls: Map<String, String> = emptyMap(),
        locale: Locale = Locale.getDefault(),
    ): AgentOffer? {
        val event = parseObject(eventJson) ?: return null
        val content = event["content"] as? JsonObject ?: return null
        val sender = event.text("sender")
        val users = content["users"] as? JsonArray ?: return null
        val entries = content["agents"] as? JsonArray ?: return null
        if (content.long("v") != VERSION || !isMainAgentOf(me.value, sender)) return null
        if (users.none { it.textOrNull() == me.value }) return null

        val agents = entries
            .mapNotNull { entry ->
                val fields = entry as? JsonObject ?: return@mapNotNull null
                val name = fields.text("name") ?: return@mapNotNull null
                val userId = fields.text("mxid")?.takeIf(MatrixPatterns::isUserId) ?: return@mapNotNull null
                SpaceAgent(
                    name = name,
                    label = fields.text("label") ?: name,
                    userId = UserId(userId),
                    isMain = userId == sender,
                    description = fields.text("description"),
                    avatarUrl = avatarUrls[userId],
                )
            }
            .distinctBy { it.name }
        val main = agents.firstOrNull { it.isMain } ?: return null
        val collator = labelCollator(locale)
        val others = agents.filter { it !== main }.sortedWith { a, b -> collator.compare(a.label, b.label) }
        return AgentOffer(
            main = main,
            agents = (listOf(main) + others).toImmutableList(),
            canCreate = content.boolean("create"),
        )
    }

    /** The pictures of the members of a room, from the answer of `joined_members`. */
    fun parseAvatarUrls(joinedMembersJson: String): Map<String, String> {
        val joined = parseObject(joinedMembersJson)?.get("joined") as? JsonObject ?: return emptyMap()
        return joined.mapNotNull { (userId, member) ->
            (member as? JsonObject)?.text("avatar_url")?.let { userId to it }
        }.toMap()
    }

    /** The `m.space.child` content of a new room. */
    fun spaceChildContent(serverName: String, choice: AgentChoice): String = buildJsonObject {
        put("via", buildJsonArray { add(JsonPrimitive(serverName)) })
        put("suggested", false)
        put(CHOICE_KEY, choiceContent(choice))
    }.toString()

    /** The `m.space.parent` content of a new room, as the SDK writes it. */
    fun spaceParentContent(serverName: String): String = buildJsonObject {
        put("via", buildJsonArray { add(JsonPrimitive(serverName)) })
        put("canonical", true)
    }.toString()

    /**
     * The content of the `m.space.child` event asking again for an agent: only the choice changes. The server drops an
     * event identical to the current one, so the date [at] makes each request a new one. `null` if [eventJson] isn't an event.
     */
    fun askAgainContent(eventJson: String, choice: AgentChoice, at: Long): String? {
        val content = parseObject(eventJson)?.get("content") as? JsonObject ?: return null
        val wasUnnamed = (content[CHOICE_KEY] as? JsonObject)?.boolean("unnamed") == true
        val newChoice = if (choice is AgentChoice.New) AgentChoice.New(isUnnamed = choice.isUnnamed || wasUnnamed) else choice
        return JsonObject(content + (CHOICE_KEY to choiceContent(newChoice, at))).toString()
    }

    /** The choice [me] wrote in a `m.space.child` event, `null` if there is none or somebody else wrote it. */
    fun parseChoice(eventJson: String, me: UserId): ReadChoice? {
        val event = parseObject(eventJson) ?: return null
        val asked = (event["content"] as? JsonObject)?.get(CHOICE_KEY) as? JsonObject ?: return null
        if (event.text("sender") != me.value) return null
        val sentAt = event.long("origin_server_ts") ?: return null
        val choice = if (asked.boolean("new")) {
            AgentChoice.New(isUnnamed = asked.boolean("unnamed"))
        } else {
            AgentChoice.Existing(asked.text("name") ?: return null)
        }
        return ReadChoice(choice, sentAt)
    }

    /** `@<person>.main` on their server; the oldest main agents bear the first part of the person's name only. */
    private fun isMainAgentOf(me: String, sender: String?): Boolean {
        val (person, server) = mainAgentRegex.find(sender.orEmpty())?.destructured ?: return false
        return me == person + server || me.startsWith("$person.") && me.endsWith(server)
    }

    private fun choiceContent(choice: AgentChoice, at: Long? = null): JsonObject = buildJsonObject {
        put("v", VERSION)
        when (choice) {
            is AgentChoice.Existing -> put("name", choice.name)
            is AgentChoice.New -> {
                put("new", true)
                if (choice.isUnnamed) put("unnamed", true)
            }
        }
        if (at != null) put("at", at)
    }

    /** Case only breaks ties, accents sort as in the language, and "Agent 2" comes before "Agent 10". */
    private fun labelCollator(locale: Locale): Collator = Collator.getInstance(locale).also {
        (it as? RuleBasedCollator)?.numericCollation = true
    }

    private fun parseObject(json: String): JsonObject? = try {
        Json.parseToJsonElement(json) as? JsonObject
    } catch (_: SerializationException) {
        null
    }

    private fun JsonElement.textOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.text(key: String): String? = get(key)?.textOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
    private fun JsonObject.boolean(key: String): Boolean = (get(key) as? JsonPrimitive)?.let { !it.isString && it.content == "true" } == true
}

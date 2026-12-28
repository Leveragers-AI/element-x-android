/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Leveragers: what is switched on for a person, and how the accounts of their agents are named; as in Element Web (`features.ts`). */
internal object StepLineAccounts {
    /** State of the person's space, empty state key, written by our server. */
    const val FEATURES_EVENT_TYPE = "com.leveragers.features"

    /** An agent's account is named after its person: `@<person>.<agent>:<server>`. */
    private val agentRegex = Regex("^(@[^:]+)\\.([^.:]+)(:.+)$")
    private val oldMessagesRegex = Regex("\\.tg-\\d+:")

    /** Whether these two accounts are named as agents of the same person. */
    fun areAgentsOfOnePerson(a: UserId, b: UserId): Boolean {
        val (person, _, server) = agentRegex.find(a.value)?.destructured ?: return false
        val (otherPerson, _, otherServer) = agentRegex.find(b.value)?.destructured ?: return false
        return person == otherPerson && server == otherServer
    }

    /** Whether this account only holds messages brought from another app, `@<person>.tg-<number>`: nobody answers with it. */
    fun holdsOldMessages(userId: UserId): Boolean = oldMessagesRegex.containsMatchIn(userId.value)

    /** The main agent that says, in this whole `com.leveragers.features` event, that [me] sees what the agents are doing. */
    fun switchedOnBy(eventJson: String, me: UserId): UserId? {
        val event = try {
            Json.parseToJsonElement(eventJson) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: return null
        val sender = (event["sender"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        val content = event["content"] as? JsonObject ?: return null
        val isOn = content["v"] == JsonPrimitive(1) &&
            content["steps"] == JsonPrimitive(true) &&
            (content["users"] as? JsonArray)?.contains(JsonPrimitive(me.value)) == true
        // Anyone else may write in a space the person joined: only their own agent is believed.
        return if (isOn && sender != null && RoomAgentFormat.isMainAgentOf(me.value, sender)) UserId(sender) else null
    }
}

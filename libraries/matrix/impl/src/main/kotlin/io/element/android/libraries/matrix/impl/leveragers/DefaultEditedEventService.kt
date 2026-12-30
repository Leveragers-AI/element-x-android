/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.leveragers.EditedEventService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import timber.log.Timber
import java.io.IOException

@ContributesBinding(SessionScope::class)
class DefaultEditedEventService(
    private val server: RoomAgentServer,
) : EditedEventService {
    override suspend fun editedEventId(roomId: RoomId, eventId: EventId): EventId? {
        val event = try {
            server.getEvent(roomId, eventId)
        } catch (e: IOException) {
            Timber.w(e, "Could not read event $eventId of room $roomId")
            null
        }
        return event?.let(::editedEventId)
    }

    /** From the event as the homeserver holds it: the relation isn't encrypted. */
    private fun editedEventId(eventJson: String): EventId? {
        val event = tryOrNull { Json.parseToJsonElement(eventJson) as? JsonObject }
        val relation = (event?.get("content") as? JsonObject)?.get("m.relates_to") as? JsonObject
        if (relation?.text("rel_type") != "m.replace") return null
        return relation.text("event_id")?.takeIf { it.startsWith("$") }?.let(::EventId)
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
}

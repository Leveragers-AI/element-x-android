/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import io.element.android.libraries.core.data.tryOrNull
import io.element.android.libraries.matrix.api.core.EventId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Leveragers: the content of a room's `m.marked_unread` account data, with the first unread message in an extra field.
 * This format is shared with Element Web and the iOS app: don't change it.
 */
object UnreadFromContent {
    const val EVENT_TYPE = "m.marked_unread"
    private const val UNREAD = "unread"
    private const val FROM = "com.leveragers.from"

    /** The message the room is marked as unread from, if any. */
    fun parse(content: String): EventId? {
        val json = tryOrNull { Json.parseToJsonElement(content) as? JsonObject } ?: return null
        val unread = (json[UNREAD] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull
        val from = (json[FROM] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return from?.takeIf { unread == true && it.startsWith("$") }?.let(::EventId)
    }

    fun of(eventId: EventId): String = buildJsonObject {
        put(UNREAD, true)
        put(FROM, eventId.value)
    }.toString()

    /** The content of a room which isn't marked anymore. */
    val cleared: String = buildJsonObject { put(UNREAD, false) }.toString()
}

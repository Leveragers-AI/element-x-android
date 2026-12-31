/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.encryption

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder

/**
 * Leveragers: what the homeserver says of the recovery of the account, asked each time: what the phone knows may be late.
 * Everything throws when the homeserver can't be reached, or when its answer isn't clear.
 */
interface RecoveryAccountServer {
    /** Whether the account has a recovery key. */
    suspend fun hasRecoveryKey(): Boolean

    /**
     * Whether no recovery key was ever created on the account, and nobody turned the key backup or recovery off: turning them
     * off also leaves the account without a key, but with a mark. The rule of our Element Web (`isSetupUnfinished`).
     */
    suspend fun isWithoutRecoveryByAccident(): Boolean

    /** The current key backup, `null` if there is none. */
    suspend fun keyBackup(): ServerKeyBackup?

    suspend fun deleteKeyBackup(version: String)
}

data class ServerKeyBackup(
    val version: String,
    /** How many message keys it holds. */
    val count: Long,
)

class HttpRecoveryAccountServer(
    homeserverUrl: String,
    userId: String,
    private val accessToken: suspend () -> String?,
    private val http: EscrowHttp = UrlConnectionEscrowHttp(),
) : RecoveryAccountServer {
    private val clientUrl = "${homeserverUrl.trimEnd('/')}/_matrix/client/v3"
    private val accountDataUrl = "$clientUrl/user/${encodePathSegment(userId)}/account_data"

    override suspend fun hasRecoveryKey(): Boolean = accountData(RecoveryKeyEscrow.DEFAULT_KEY_EVENT_TYPE).containsKey("key")

    override suspend fun isWithoutRecoveryByAccident(): Boolean =
        !hasRecoveryKey() &&
            // Whatever isn't clearly "on" counts as "off".
            accountData("m.key_backup").isAbsentOr("enabled", true) &&
            accountData("m.org.matrix.custom.backup_disabled").isAbsentOr("disabled", false) &&
            accountData("io.element.recovery").isAbsentOr("enabled", true)

    override suspend fun keyBackup(): ServerKeyBackup? {
        val backup = getOrNull("$clientUrl/room_keys/version") ?: return null
        return ServerKeyBackup(
            version = backup["version"]?.jsonPrimitive?.contentOrNull ?: throw IOException("Key backup without version"),
            count = backup["count"]?.jsonPrimitive?.longOrNull ?: throw IOException("Key backup without count"),
        )
    }

    override suspend fun deleteKeyBackup(version: String) {
        val status = http.delete("$clientUrl/room_keys/version/${encodePathSegment(version)}", token())
        if (status != HttpURLConnection.HTTP_OK) throw IOException("HTTP $status deleting the key backup")
    }

    /** Empty when it was never written. */
    private suspend fun accountData(type: String): JsonObject = getOrNull("$accountDataUrl/$type") ?: JsonObject(emptyMap())

    private fun JsonObject.isAbsentOr(name: String, expected: Boolean): Boolean {
        val value: JsonElement = get(name) ?: return true
        return value.jsonPrimitive.booleanOrNull == expected
    }

    /** `null` only when the homeserver says that there is nothing there: a proxy may also answer 404. */
    private suspend fun getOrNull(url: String): JsonObject? {
        val response = http.get(url, token())
        val body = try {
            Json.parseToJsonElement(response.body.orEmpty()).jsonObject
        } catch (e: IllegalArgumentException) {
            throw IOException("Unreadable answer (HTTP ${response.status})", e)
        }
        return when {
            response.status == HttpURLConnection.HTTP_OK -> body
            response.status == HttpURLConnection.HTTP_NOT_FOUND && body["errcode"]?.jsonPrimitive?.contentOrNull == "M_NOT_FOUND" -> null
            else -> throw IOException("HTTP ${response.status}")
        }
    }

    private suspend fun token(): String = accessToken()?.takeIf { it.isNotEmpty() } ?: throw IOException("No access token")
}

internal fun encodePathSegment(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

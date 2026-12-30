/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.seconds

/**
 * Leveragers: what the app and our server say to each other so that a room shows what its agent is doing. Only to-device
 * messages: nothing is written in the room. Shared with Element Web (`contract.ts`) and the iOS app: never change it here alone.
 */
internal object StepLineContract {
    /** This device to every device of the agent, always encrypted: it holds a key. */
    const val WATCH_EVENT_TYPE = "com.leveragers.steps.watch"

    /** The agent to this device only; in clear, except `data`. */
    const val LINE_EVENT_TYPE = "com.leveragers.steps.line"

    /** 32 bytes, drawn by this device for each room. */
    const val KEY_SIZE = 32

    /** A device says again that it looks at this interval, and gets the current sentence again. */
    val RENEW_INTERVAL = 30.seconds

    /** Without news for that long, each side forgets the other. */
    val LEASE = 90.seconds

    /** A short job shows nothing in the room list: its answer is already there. */
    val LIST_INTERVAL = 3.seconds

    /**
     * After a message of the agent, how long before its dots come back. Our server stops the typing signal a few seconds after
     * the last message of a job: sooner, the dots would flash below each answer.
     */
    val BACK_INTERVAL = 5.seconds

    /** Our server never types longer: past that, the end of the signal was missed. */
    val TYPING_INTERVAL = 600.seconds

    private const val VERSION = 1L
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private val base64 = Base64.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL)

    /** [isOn]: `false` when this device no longer looks at the room. */
    fun watchContent(roomId: String, deviceId: String, isOn: Boolean, key: ByteArray): String = buildJsonObject {
        put("v", VERSION)
        put("room_id", roomId)
        put("device_id", deviceId)
        put("on", isOn)
        put("key", Base64.encode(key))
    }.toString()

    /** `null` when the message is about another room, or not written for this [key]. */
    fun parseLine(contentJson: String, roomId: String, key: ByteArray): StepLineUpdate? {
        val content = parseObject(contentJson) ?: return null
        if (content.long("v") != VERSION || content.text("room_id") != roomId) return null
        val iv = content.bytes("iv")?.takeIf { it.size == IV_SIZE } ?: return null
        val data = content.bytes("data") ?: return null
        val update = decrypt(data, iv, roomId, key)?.let(::parseObject) ?: return null
        return StepLineUpdate(
            n = update.long("n") ?: return null,
            text = update.text("text")?.takeIf { it.isNotEmpty() },
            isWorking = (update["working"] as? JsonPrimitive)?.booleanOrNull,
        )
    }

    /** AES-256-GCM, the tag at the end. Authenticated data: the id of the room. */
    private fun decrypt(data: ByteArray, iv: ByteArray, roomId: String, key: ByteArray): String? = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(roomId.toByteArray())
        cipher.doFinal(data).decodeToString()
    } catch (_: GeneralSecurityException) {
        null
    }

    private fun parseObject(json: String): JsonObject? = try {
        Json.parseToJsonElement(json) as? JsonObject
    } catch (_: SerializationException) {
        null
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.long(key: String): Long? = (get(key) as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
    private fun JsonObject.bytes(key: String): ByteArray? = try {
        text(key)?.let(base64::decode)
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * The sentence of the moment, as our server says it.
 *
 * @property n only ever grows for a room: a sentence said again keeps its own, a new step has another.
 * @property text `null` when the agent is done, or has nothing to show yet.
 * @property isWorking whether the agent is working, `null` when the message doesn't say.
 */
internal data class StepLineUpdate(val n: Long, val text: String?, val isWorking: Boolean?)

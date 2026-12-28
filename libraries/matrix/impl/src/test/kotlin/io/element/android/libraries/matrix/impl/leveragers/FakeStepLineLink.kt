/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

/** The agents' side: what they are told, and what they say. */
internal class FakeStepLineLink : StepLineLink {
    data class Watch(val agentId: UserId, val roomId: RoomId, val isOn: Boolean, val key: List<Byte>)

    val watches = mutableListOf<Watch>()
    val told get() = watches.map { it.isOn }
    var failures = 0

    private val messages = MutableSharedFlow<StepLineMessage>(extraBufferCapacity = 10)

    override fun messages(): Flow<StepLineMessage> = messages

    override suspend fun watch(agentId: UserId, roomId: RoomId, isOn: Boolean, key: ByteArray) {
        if (failures > 0) {
            failures--
            throw IOException("Offline")
        }
        watches.add(Watch(agentId, roomId, isOn, key.toList()))
    }

    /** What our server sends to this device. */
    fun say(
        n: Long,
        text: String? = null,
        isWorking: Boolean? = null,
        sender: UserId = watches.last().agentId,
        roomId: RoomId = watches.last().roomId,
        sealedFor: RoomId = roomId,
        key: ByteArray = watches.last().key.toByteArray(),
    ) {
        val update = buildJsonObject {
            put("n", n)
            if (text != null) put("text", text)
            if (isWorking != null) put("working", isWorking)
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = ByteArray(12) { n.toByte() }
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(sealedFor.value.toByteArray())
        val content = buildJsonObject {
            put("v", 1)
            put("room_id", roomId.value)
            put("iv", Base64.encode(iv))
            put("data", Base64.encode(cipher.doFinal(update.toString().toByteArray())))
        }
        check(messages.tryEmit(StepLineMessage(sender, content.toString())))
    }
}

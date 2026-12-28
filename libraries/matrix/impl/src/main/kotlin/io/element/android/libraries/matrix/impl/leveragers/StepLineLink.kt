/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.impl.RustMatrixClient
import io.element.android.libraries.matrix.impl.rtc.toDeviceMessages
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

/** A `com.leveragers.steps.line` received by this device. */
data class StepLineMessage(val senderId: UserId, val contentJson: String)

/** Leveragers: the to-device messages [RoomStepLines] exchanges with the agent of a room. */
interface StepLineLink {
    /** What the agents say to this device while collected. */
    fun messages(): Flow<StepLineMessage>

    /** Tells the agent whether this device looks at the room, and the key that seals what it says back. Throws when it can't be told. */
    suspend fun watch(agentId: UserId, roomId: RoomId, isOn: Boolean, key: ByteArray)
}

@ContributesBinding(SessionScope::class)
class DefaultStepLineLink(
    private val client: MatrixClient,
    private val dispatchers: CoroutineDispatchers,
) : StepLineLink {
    private val innerClient get() = (client as RustMatrixClient).innerClient

    override fun messages(): Flow<StepLineMessage> = innerClient
        .toDeviceMessages(listOf(StepLineContract.LINE_EVENT_TYPE), dispatchers)
        .map { StepLineMessage(UserId(it.sender), it.contentJson) }

    override suspend fun watch(agentId: UserId, roomId: RoomId, isOn: Boolean, key: ByteArray) = withContext(dispatchers.io) {
        val content = StepLineContract.watchContent(roomId.value, client.deviceId.value, isOn, key)
        val outcome = innerClient.sendEncryptedToDeviceMessage(StepLineContract.WATCH_EVENT_TYPE, mapOf(agentId.value to listOf(ALL_DEVICES)), content)
        if (outcome.failures.isNotEmpty()) throw IOException("Not delivered to ${outcome.failures}")
    }

    private companion object {
        const val ALL_DEVICES = "*"
    }
}

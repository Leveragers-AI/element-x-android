/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.matrix.api.leveragers.SpaceAgent

internal class RoomAgentPreviewParam : PreviewParameterProvider<RoomAgent> {
    private val nagomi = SpaceAgent(name = "main", label = "Nagomi", userId = UserId("@camille.main:example.org"), isMain = true)
    private val hibiki = SpaceAgent(name = "hibiki", label = "Hibiki", userId = UserId("@camille.hibiki:example.org"), isMain = false)
    override val values: Sequence<RoomAgent>
        get() = sequenceOf(
            RoomAgent(RoomAgent.Status.Arriving, hibiki, isCreating = false, main = nagomi),
            RoomAgent(RoomAgent.Status.Here, hibiki, isCreating = false, main = nagomi),
            RoomAgent(RoomAgent.Status.Here, nagomi, isCreating = true, main = nagomi),
            RoomAgent(RoomAgent.Status.Missing, hibiki, isCreating = false, main = nagomi),
            RoomAgent(RoomAgent.Status.Missing, nagomi, isCreating = true, main = nagomi),
        )
}

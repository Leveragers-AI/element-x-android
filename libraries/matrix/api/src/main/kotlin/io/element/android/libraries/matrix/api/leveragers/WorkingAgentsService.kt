/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.api.leveragers

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.StateFlow

/**
 * Leveragers: the agents of the person that are working, for the room list. From the typing signal only, that the app receives
 * for every room: nothing more is asked to the server.
 */
fun interface WorkingAgentsService {
    /** The name of the agent to show in each room. The rooms are followed from the first call, for as long as the session lives. */
    fun names(): StateFlow<Map<RoomId, String>>
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.test.leveragers

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.leveragers.WorkingAgentsService
import kotlinx.coroutines.flow.MutableStateFlow

class FakeWorkingAgentsService : WorkingAgentsService {
    val names = MutableStateFlow<Map<RoomId, String>>(emptyMap())

    override fun names() = names
}

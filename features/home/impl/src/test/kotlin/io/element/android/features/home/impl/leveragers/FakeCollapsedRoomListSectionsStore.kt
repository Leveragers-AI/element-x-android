/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.leveragers

import kotlinx.coroutines.flow.MutableStateFlow

class FakeCollapsedRoomListSectionsStore(
    initialKeys: Set<String> = emptySet(),
) : CollapsedRoomListSectionsStore {
    override val collapsedKeys = MutableStateFlow(initialKeys)

    override suspend fun toggle(key: String) {
        collapsedKeys.value = if (key in collapsedKeys.value) collapsedKeys.value - key else collapsedKeys.value + key
    }
}

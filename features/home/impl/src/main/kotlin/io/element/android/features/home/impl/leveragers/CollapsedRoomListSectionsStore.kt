/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.leveragers

import android.content.Context
import androidx.core.content.edit
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.ApplicationContext
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Leveragers: the home screen sections collapsed on this device, as in the iOS app. Each one is remembered by the
 * space shown and the section's tag in Element Web, as `<space ID or "home">|<section tag>`.
 */
interface CollapsedRoomListSectionsStore {
    /** The keys of the collapsed sections, see [collapseKey]. */
    val collapsedKeys: StateFlow<Set<String>>

    /** Collapses the section of the given key, or expands it if it is collapsed. */
    suspend fun toggle(key: String)

    companion object {
        /** The key of a section of the given space, or of the home screen without a space. */
        fun collapseKey(spaceId: String?, kind: RoomListSection.Kind): String = "${spaceId ?: "home"}|${kind.webTag}"
    }
}

@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultCollapsedRoomListSectionsStore(
    private val client: MatrixClient,
    private val dispatchers: CoroutineDispatchers,
    @ApplicationContext private val context: Context,
) : CollapsedRoomListSectionsStore {
    private val preferences by lazy { context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE) }
    private val keys by lazy { MutableStateFlow(preferences.getStringSet(client.sessionId.value, null).orEmpty().toSet()) }

    // A single read-only view of the keys, built at the first read: the presenter collects it on every recomposition.
    override val collapsedKeys: StateFlow<Set<String>> by lazy { keys.asStateFlow() }

    override suspend fun toggle(key: String) = withContext(dispatchers.io) {
        keys.update { if (key in it) it - key else it + key }
        preferences.edit { putStringSet(client.sessionId.value, keys.value) }
    }

    private companion object {
        const val PREFERENCES_NAME = "leveragers_collapsed_room_list_sections"
    }
}

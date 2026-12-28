/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.roomdetails.impl.search

sealed interface RoomSearchEvent {
    /** The end of the list is visible. */
    data object ReachedBottom : RoomSearchEvent

    /** Search further, or try again after an error. */
    data object SearchFurther : RoomSearchEvent
}

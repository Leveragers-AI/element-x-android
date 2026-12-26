/*
 * Copyright 2026 Leveragers.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.room

import com.google.common.truth.Truth.assertThat
import io.element.android.appconfig.TimelineConfig
import io.element.android.libraries.matrix.api.room.join.JoinRule
import org.junit.Test
import uniffi.matrix_sdk_ui.TimelineEventCondition
import uniffi.matrix_sdk_ui.TimelineEventFilter
import uniffi.ruma_events.TimelineEventType

class RustTimelineEventFilterFactoryTest {
    @Test
    fun `the line saying that encryption is enabled is hidden, the name and the topic of the room are still shown`() {
        val filter = RustTimelineEventFilterFactory().create(
            joinRule = JoinRule.Invite,
            isEncrypted = true,
            excludedStateTypes = TimelineConfig.excludedEvents,
        )
        val hidden = (filter as TimelineEventFilter.Exclude).v1
            .filterIsInstance<TimelineEventCondition.EventType>()
            .map { it.v1 }
        // By type: comparing these values calls the native code of the SDK, which isn't there in unit tests.
        assertThat(hidden.any { it is TimelineEventType.RoomEncryption }).isTrue()
        assertThat(hidden.any { it is TimelineEventType.RoomName }).isFalse()
        assertThat(hidden.any { it is TimelineEventType.RoomTopic }).isFalse()
    }
}

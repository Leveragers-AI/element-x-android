/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.AN_EVENT_ID
import org.junit.Test

class UnreadFromContentTest {
    @Test
    fun `the chosen message is read`() {
        assertThat(UnreadFromContent.parse("""{"unread":true,"com.leveragers.from":"${AN_EVENT_ID.value}","other":1}""")).isEqualTo(AN_EVENT_ID)
    }

    @Test
    fun `what is written is the format shared with the web and iOS`() {
        val content = UnreadFromContent.of(AN_EVENT_ID)
        assertThat(content).isEqualTo("""{"unread":true,"com.leveragers.from":"${AN_EVENT_ID.value}"}""")
        assertThat(UnreadFromContent.parse(content)).isEqualTo(AN_EVENT_ID)
    }

    @Test
    fun `any other content is ignored`() {
        listOf(
            """{"unread":false,"com.leveragers.from":"${'$'}event"}""",
            """{"unread":"true","com.leveragers.from":"${'$'}event"}""",
            """{"unread":1,"com.leveragers.from":"${'$'}event"}""",
            """{"com.leveragers.from":"${'$'}event"}""",
            """{"unread":true}""",
            """{"unread":true,"com.leveragers.from":null}""",
            """{"unread":true,"com.leveragers.from":42}""",
            """{"unread":true,"com.leveragers.from":["${'$'}event"]}""",
            """{"unread":true,"com.leveragers.from":"event"}""",
            """{"unread":true,"com.leveragers.from":""}""",
            """["${'$'}event"]""",
            "not json",
            "",
        ).forEach { content ->
            assertThat(UnreadFromContent.parse(content)).isNull()
        }
    }
}

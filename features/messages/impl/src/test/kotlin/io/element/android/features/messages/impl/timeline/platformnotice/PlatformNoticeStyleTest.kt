/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.R
import org.junit.Test

class PlatformNoticeStyleTest {
    @Test
    fun `an app has the hue it has on the web and in Mission Control`() {
        val hues = listOf("lectures", "ventes", "planning", "suivi-tresorerie", "planning-equipe").associateWith { PlatformNoticeStyle.appHue(it) }
        assertThat(hues).containsExactly("lectures", 210, "ventes", 350, "planning", 285, "suivi-tresorerie", 210, "planning-equipe", 285)
        // The hash of this one is the lowest Int, which has no positive counterpart.
        assertThat("polygenelubricants".hashCode()).isEqualTo(Int.MIN_VALUE)
        assertThat(PlatformNoticeStyle.appHue("polygenelubricants")).isEqualTo(320)
    }

    @Test
    fun `an app's icon is guessed from its title, then from its description`() {
        assertThat(PlatformNoticeStyle.appIcon("Trésorerie", "Planning")).isEqualTo(R.drawable.ic_platform_notice_app_chart)
        assertThat(PlatformNoticeStyle.appIcon("Zoé", "Les LIVRES en cours")).isEqualTo(R.drawable.ic_platform_notice_app_book)
        assertThat(PlatformNoticeStyle.appIcon("Zoé", null)).isEqualTo(R.drawable.ic_platform_notice_app_window)
    }
}

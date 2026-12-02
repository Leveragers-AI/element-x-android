/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import com.google.common.truth.Truth.assertThat
import io.element.android.appconfig.LeveragersConfig
import org.jsoup.Jsoup
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class LeveragersNoticeStyleTest {
    @Before
    fun setUp() {
        assumeTrue(LeveragersConfig.HAS_WEB_NOTICE_STYLE)
    }

    @Test
    fun `a one-line notice is short`() {
        val notice = aNotice(body = "Appel terminé")
        assertThat(LeveragersNoticeStyle.isShortNotice(notice)).isTrue()
        assertThat(LeveragersNoticeStyle.isFormattedNotice(notice)).isFalse()
    }

    @Test
    fun `a notice with several lines or bold text is formatted`() {
        assertThat(LeveragersNoticeStyle.isFormattedNotice(aNotice(body = "Bilan\nTout est au vert"))).isTrue()
        assertThat(LeveragersNoticeStyle.isFormattedNotice(aNotice(body = "Bilan prêt", html = "<strong>Bilan</strong> prêt"))).isTrue()
        assertThat(LeveragersNoticeStyle.isFormattedNotice(aNotice(body = "Un Deux", html = "<p>Un</p><p>Deux</p>"))).isTrue()
    }

    @Test
    fun `other messages are not notices`() {
        val text = aTimelineItemTextContent(body = "Appel terminé")
        assertThat(LeveragersNoticeStyle.isShortNotice(text)).isFalse()
        assertThat(LeveragersNoticeStyle.isFormattedNotice(text)).isFalse()
    }

    private fun aNotice(body: String, html: String? = null) = aTimelineItemNoticeContent(body = body).copy(
        htmlDocument = html?.let(Jsoup::parse),
    )
}

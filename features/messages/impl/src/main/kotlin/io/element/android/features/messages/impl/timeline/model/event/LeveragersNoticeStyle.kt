/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.model.event

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import io.element.android.appconfig.LeveragersConfig
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.messageFromOtherBackground

/**
 * Leveragers: notices (`m.notice`, the agents' system messages) as on Element Web (config v11) and in the iOS app: a
 * short one is small grey text without a bubble, a formatted one sits on a white card with a fine beige border.
 * Element's colours in the dark theme.
 */
object LeveragersNoticeStyle {
    /** Whether [content] is shown as a short grey line, see [LeveragersConfig.HAS_WEB_NOTICE_STYLE]. */
    fun isShortNotice(content: TimelineItemEventContent): Boolean {
        return LeveragersConfig.HAS_WEB_NOTICE_STYLE && content is TimelineItemNoticeContent && !content.isFormatted()
    }

    /** Whether [content] is shown on a card, see [LeveragersConfig.HAS_WEB_NOTICE_STYLE]. */
    fun isFormattedNotice(content: TimelineItemEventContent): Boolean {
        return LeveragersConfig.HAS_WEB_NOTICE_STYLE && content is TimelineItemNoticeContent && content.isFormatted()
    }

    @Composable
    @ReadOnlyComposable
    fun cardBackground(): Color = if (ElementTheme.isLightTheme) Color.White else ElementTheme.colors.messageFromOtherBackground

    @Composable
    @ReadOnlyComposable
    fun cardBorder(): Color = if (ElementTheme.isLightTheme) Color(0xFFE6E2DA) else ElementTheme.colors.borderInteractiveSecondary

    @Composable
    @ReadOnlyComposable
    fun shortNoticeText(): Color = if (ElementTheme.isLightTheme) Color(0xFF0F1627).copy(alpha = 0.62f) else ElementTheme.colors.textSecondary

    /** Bold text or several lines (paragraphs, lists, headings...) make a notice formatted, like on Element Web. */
    private fun TimelineItemNoticeContent.isFormatted(): Boolean {
        if (body.trim().contains('\n')) return true
        val document = htmlDocument ?: return false
        return document.select(FORMATTED_TAGS).isNotEmpty() || document.select("p").size > 1
    }

    private const val FORMATTED_TAGS = "b, strong, h1, h2, h3, h4, h5, h6, ul, ol, pre, table, blockquote, br, hr"
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import io.element.android.features.messages.impl.R
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.Kind
import kotlin.math.abs

/** Leveragers: the colours of a platform card's icon, on a background going from [start] to [end]. */
data class PlatformNoticeTint(val start: Color, val end: Color, val icon: Color)

/** Leveragers: the icon of a platform card and its colours, the same as in the iOS app and on Element Web. */
object PlatformNoticeStyle {
    private val hues = listOf(255, 285, 320, 350, 180, 210)

    // The order matters, the first family with a matching word wins.
    private val appFamilies = listOf(
        "tableau de bord|dashboard|kpi|objectif|statisti|usage|indicateur|mission control" to R.drawable.ic_platform_notice_app_dashboard,
        "courbe|tresorerie|prevision|vente|chiffre d.affaires|satisfaction|evolution" to R.drawable.ic_platform_notice_app_chart,
        "planning|agenda|calendrier|conge|reservation|rendez|horaire|semaine" to R.drawable.ic_platform_notice_app_calendar,
        "lecture|livre|bibliotheque" to R.drawable.ic_platform_notice_app_book,
        "carte|tournee|itineraire|adresse|magasin|agence" to R.drawable.ic_platform_notice_app_map,
        "formulaire|inscription|devis|questionnaire|demande|sondage|calculat" to R.drawable.ic_platform_notice_app_form,
        "recrutement|candidat|pipeline|ticket|onboarding|prospect|kanban|projet" to R.drawable.ic_platform_notice_app_board,
        "facture|stock|inventaire|annuaire|liste|tableau|frais|catalogue|contrat" to R.drawable.ic_platform_notice_app_table,
        "discussion|chat|messag|conversation" to R.drawable.ic_platform_notice_app_chat,
        "veille|presse|note|page|documentation|connaissance|guide|blog|article" to R.drawable.ic_platform_notice_app_page,
    ).map { (words, icon) -> Regex(words, RegexOption.IGNORE_CASE) to icon }

    /** The hue of an app, from its technical name. */
    fun appHue(app: String): Int = hues[(abs(app.hashCode().toLong()) % hues.size).toInt()]

    /** The icon of an app, guessed from its title, then from its description. */
    @DrawableRes
    fun appIcon(title: String, description: String?): Int {
        return listOfNotNull(title, description).firstNotNullOfOrNull { text ->
            val plainText = text.withoutDiacritics()
            appFamilies.firstOrNull { (words, _) -> words.containsMatchIn(plainText) }?.second
        } ?: R.drawable.ic_platform_notice_app_window
    }

    @DrawableRes
    fun icon(kind: Kind): Int = when (kind) {
        is Kind.AppShared -> appIcon(kind.title, kind.description)
        is Kind.SkillShared -> R.drawable.ic_platform_notice_skill
        is Kind.KeyRequest -> R.drawable.ic_platform_notice_lock
        is Kind.ConnectRequest -> R.drawable.ic_platform_notice_plug
        is Kind.IntegrationBroken,
        is Kind.ClaudeLogin -> R.drawable.ic_platform_notice_unplug
        is Kind.UsageLimit -> R.drawable.ic_platform_notice_clock
        Kind.ClaudeRestored,
        Kind.UsageRestored -> R.drawable.ic_platform_notice_check
        is Kind.MessageHeld -> R.drawable.ic_platform_notice_hourglass
        Kind.MessageUnread,
        Kind.MessageFailed -> R.drawable.ic_platform_notice_message
        is Kind.Secret -> R.drawable.ic_platform_notice_key
    }

    fun tint(kind: Kind, isLight: Boolean): PlatformNoticeTint = when (kind) {
        is Kind.AppShared -> appTint(appHue(kind.app), isLight)
        is Kind.SkillShared -> if (isLight) tint(0xFFE7EDF6, 0xFF2E4A8A) else tint(0xFF23324F, 0xFFA9C1F0)
        is Kind.KeyRequest,
        is Kind.ConnectRequest,
        is Kind.Secret -> if (isLight) tint(0xFFF0EBE3, 0xFF0F1627) else tint(0xFF34383F, 0xFFEBEEF2)
        Kind.ClaudeRestored,
        Kind.UsageRestored -> if (isLight) tint(0xFFE2F0E5, 0xFF23603A) else tint(0xFF1F3A29, 0xFF9BD6AE)
        is Kind.IntegrationBroken,
        is Kind.ClaudeLogin,
        is Kind.UsageLimit,
        is Kind.MessageHeld,
        Kind.MessageUnread,
        Kind.MessageFailed -> if (isLight) tint(0xFFF8ECD8, 0xFF7A4E0E) else tint(0xFF43321A, 0xFFF0C987)
    }

    /** The web's `oklch` colours for each of the [hues]. */
    private fun appTint(hue: Int, isLight: Boolean): PlatformNoticeTint = when (hue) {
        255 -> if (isLight) tint(0xFFEFF8FF, 0xFFCCE4FF, 0xFF265085) else tint(0xFF293E5A, 0xFF1A2C44, 0xFFB0D4FF)
        285 -> if (isLight) tint(0xFFF5F5FF, 0xFFDDDDFF, 0xFF4B4684) else tint(0xFF3A3959, 0xFF292743, 0xFFCBCBFF)
        320 -> if (isLight) tint(0xFFFCF3FF, 0xFFF1D7F6, 0xFF683C71) else tint(0xFF4A334F, 0xFF36233B, 0xFFE7C2F0)
        350 -> if (isLight) tint(0xFFFFF2F8, 0xFFFCD4E6, 0xFF773657) else tint(0xFF533141, 0xFF3E202F, 0xFFF8BDD8)
        180 -> if (isLight) tint(0xFFEBFBF7, 0xFFBEEDE2, 0xFF006152) else tint(0xFF14463E, 0xFF04332C, 0xFF9AE2D3)
        else -> if (isLight) tint(0xFFEAFAFE, 0xFFBCEBF4, 0xFF005D6E) else tint(0xFF10454D, 0xFF003239, 0xFF96DFEC)
    }

    private fun tint(background: Long, icon: Long) = tint(background, background, icon)

    private fun tint(start: Long, end: Long, icon: Long) = PlatformNoticeTint(start = Color(start), end = Color(end), icon = Color(icon))
}

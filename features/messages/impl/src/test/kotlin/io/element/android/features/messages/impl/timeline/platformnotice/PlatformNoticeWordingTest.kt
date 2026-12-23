/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.HeldReason
import io.element.android.features.messages.impl.timeline.platformnotice.PlatformNotice.Kind
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.RoomMembersState
import io.element.android.libraries.matrix.api.room.RoomMembershipState
import io.element.android.libraries.matrix.api.room.activeRoomMembers
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** Leveragers: the cases of `PlatformNoticeWordingTests` in the iOS app, the texts are the same word for word. */
class PlatformNoticeWordingTest : RobolectricTest() {
    private val kinds = listOf(
        Kind.AppShared(by = "Ashad", app = "lectures", title = "Lectures", description = "Books of the team", url = URL),
        Kind.SkillShared(by = "Ashad", title = "relances", url = URL),
        Kind.KeyRequest(service = "Axonaut", minutes = null, url = URL),
        Kind.ConnectRequest(service = "Gmail", minutes = 15, url = URL),
        Kind.IntegrationBroken(service = "Gmail", account = "lea@example.org", url = URL),
        Kind.ClaudeLogin(url = URL),
        Kind.ClaudeRestored,
        Kind.UsageLimit(resetsAt = null, willResume = true),
        Kind.UsageRestored,
        Kind.MessageHeld(reason = HeldReason.Limit, url = URL),
        Kind.MessageHeld(reason = HeldReason.ClaudeLogin, url = URL),
        Kind.MessageUnread,
        Kind.MessageFailed,
    )

    @Test
    fun `the person concerned reads what happened to them and what to do, in English`() {
        assertThat(kinds.map { text(it, PlatformNoticeReader.PersonConcerned, Locale.ENGLISH) }).containsExactly(
            "**Ashad** just shared an app with you | Lectures | Books of the team | [Open]",
            "**Ashad** just shared a skill with you | relances | Choose which agents will use it | [View skill]",
            "To connect **Axonaut**, Kimi needs your key | Axonaut key | Secure page | [Add my key]",
            "To use **Gmail**, Kimi needs you to connect your account | Gmail account | Link valid for 15 minutes | [Connect]",
            "Gmail has stopped working | lea@example.org | Reconnect your account so your agents can use it. | [Reconnect]",
            "Your Claude account is disconnected | Your messages are saved and will be processed once you reconnect. | [Reconnect]",
            "Your Claude account is reconnected | You can carry on, your messages on hold are being processed.",
            "You've reached your usage limit | Kimi will then pick up your last request.",
            "Kimi can reply to you again | Your usage limit has reset.",
            "Your message is on hold | It will be processed as soon as your usage limit resets.",
            "Your message is on hold | It will be processed as soon as your Claude account is reconnected. | [Reconnect]",
            "Kimi couldn't read your message | Send it again to get an answer.",
            "Your message wasn't processed | Try again in a few moments.",
        ).inOrder()
    }

    @Test
    fun `the person concerned reads the same in French`() {
        assertThat(kinds.map { text(it, PlatformNoticeReader.PersonConcerned) }).containsExactly(
            "**Ashad** vient de te partager une application | Lectures | Books of the team | [Ouvrir]",
            "**Ashad** vient de te partager un skill | relances | Choisis les agents qui vont l'utiliser | [Voir le skill]",
            "Pour connecter **Axonaut**, Kimi a besoin de ta clé | Clé Axonaut | Page sécurisée | [Ajouter ma clé]",
            "Pour utiliser **Gmail**, Kimi a besoin que tu connectes ton compte | Compte Gmail | Lien valable 15 minutes | [Connecter]",
            "Gmail ne fonctionne plus | lea@example.org | Reconnecte ton compte pour que tes agents puissent s'en servir. | [Reconnecter]",
            "Ton compte Claude est déconnecté | Tes messages sont gardés et seront traités dès la reconnexion. | [Reconnecter]",
            "Ton compte Claude est reconnecté | Tu peux reprendre, tes messages en attente sont en cours de traitement.",
            "Tu as atteint ta limite d'utilisation | Kimi reprendra ta dernière demande à ce moment-là.",
            "Kimi peut de nouveau te répondre | Ta limite d'utilisation a été réinitialisée.",
            "Ton message est en attente | Il sera traité dès que ta limite d'utilisation sera réinitialisée.",
            "Ton message est en attente | Il sera traité dès que ton compte Claude sera reconnecté. | [Reconnecter]",
            "Kimi n'a pas pu lire ton message | Envoie-le à nouveau pour avoir une réponse.",
            "Ton message n'a pas été traité | Réessaie dans quelques instants.",
        ).inOrder()
    }

    @Test
    fun `the others read whom it happened to, without a button nor the account's address`() {
        assertThat(kinds.map { text(it, PlatformNoticeReader.Other("Léa")) }).containsExactly(
            "**Ashad** vient de partager une application avec Léa | Lectures | Books of the team",
            "**Ashad** vient de partager un skill avec Léa | relances",
            "Kimi a besoin de la clé Axonaut de Léa",
            "Kimi a besoin du compte Gmail de Léa",
            "Le compte Gmail de Léa ne fonctionne plus | Ses agents ne peuvent plus s'en servir.",
            "Le compte Claude de Léa est déconnecté | Ses messages sont gardés et seront traités dès la reconnexion.",
            "Le compte Claude de Léa est reconnecté | Ses messages en attente sont en cours de traitement.",
            "Léa a atteint sa limite d'utilisation | Kimi reprendra sa dernière demande à ce moment-là.",
            "Kimi peut de nouveau répondre à Léa | Sa limite d'utilisation a été réinitialisée.",
            "Le message de Léa est en attente | Il sera traité dès que sa limite d'utilisation sera réinitialisée.",
            "Le message de Léa est en attente | Il sera traité dès que son compte Claude sera reconnecté.",
            "Kimi n'a pas pu lire le message de Léa",
            "Le message de Léa n'a pas été traité",
        ).inOrder()
    }

    @Test
    fun `someone who isn't in the room is a member, with a capital at the start of a title`() {
        val unknown = PlatformNoticeReader.Other(null)
        assertThat(text(Kind.MessageFailed, unknown, Locale.ENGLISH)).isEqualTo("A member's message wasn't processed")
        assertThat(text(Kind.MessageUnread, unknown, Locale.ENGLISH)).isEqualTo("Kimi couldn't read a member's message")
        assertThat(text(Kind.UsageLimit(resetsAt = null, willResume = false), unknown)).isEqualTo("Un membre a atteint sa limite d'utilisation")
        assertThat(text(Kind.MessageFailed, unknown)).isEqualTo("Le message d'un membre n'a pas été traité")
    }

    @Test
    fun `de is elided before a vowel or a mute h`() {
        mapOf(
            "Léa" to "de Léa",
            "Arnaud" to "d'Arnaud",
            "Éliot" to "d'Éliot",
            "Hélène" to "d'Hélène",
            "Yves" to "d'Yves",
            "Yann" to "de Yann",
            "Œdipe" to "d'Œdipe",
        ).forEach { (name, expected) ->
            assertThat(text(Kind.MessageFailed, PlatformNoticeReader.Other(name))).isEqualTo("Le message $expected n'a pas été traité")
        }
    }

    @Test
    fun `a limit gives the time it resets, and the day when it's another one`() {
        val sentAt = timestamp(23)
        fun limit(day: Int, willResume: Boolean, reader: PlatformNoticeReader = PlatformNoticeReader.PersonConcerned) =
            text(Kind.UsageLimit(resetsAt = timestamp(day), willResume = willResume), reader, sentAt = sentAt, resetTime = "15:00")
        assertThat(limit(day = 23, willResume = true))
            .isEqualTo("Tu as atteint ta limite d'utilisation | Elle sera réinitialisée à 15:00. Kimi reprendra ta dernière demande à ce moment-là.")
        assertThat(limit(day = 25, willResume = false))
            .isEqualTo("Tu as atteint ta limite d'utilisation | Elle sera réinitialisée le 25/12/2026 à 15:00.")
        assertThat(limit(day = 25, willResume = false, reader = PlatformNoticeReader.Other("Léa")))
            .isEqualTo("Léa a atteint sa limite d'utilisation | La limite sera réinitialisée le 25/12/2026 à 15:00.")
        assertThat(text(Kind.UsageLimit(resetsAt = null, willResume = false), PlatformNoticeReader.PersonConcerned))
            .isEqualTo("Tu as atteint ta limite d'utilisation")
    }

    @Test
    fun `an agent without a name is your agent`() {
        assertThat(text(Kind.UsageRestored, PlatformNoticeReader.PersonConcerned, agentName = null))
            .isEqualTo("Ton agent peut de nouveau te répondre | Ta limite d'utilisation a été réinitialisée.")
    }

    @Test
    fun `the card is read from its context to its detail, without its button`() {
        val wording = wording(aPlatformNoticeContent(kinds[4]), PlatformNoticeReader.PersonConcerned, Locale.FRENCH)
        assertThat(wording.spokenText)
            .isEqualTo("Gmail ne fonctionne plus. lea@example.org. Reconnecte ton compte pour que tes agents puissent s'en servir")
    }

    @Test
    fun `the reader is the person concerned, or knows them by the name they have in the room`() {
        val lea = UserId("@lea:example.org")
        fun reader(personId: String?, displayName: String? = null, isNameAmbiguous: Boolean = false) = PlatformNoticeReader.from(
            personId = personId,
            currentUserId = UserId("@me:example.org"),
            member = aRoomMember(userId = lea, displayName = displayName, isNameAmbiguous = isNameAmbiguous),
        )
        assertThat(reader(null)).isEqualTo(PlatformNoticeReader.PersonConcerned)
        assertThat(reader("@me:example.org")).isEqualTo(PlatformNoticeReader.PersonConcerned)
        assertThat(reader(lea.value, "Léa")).isEqualTo(PlatformNoticeReader.Other("Léa"))
        assertThat(reader(lea.value, "Léa", isNameAmbiguous = true)).isEqualTo(PlatformNoticeReader.Other("Léa (@lea)"))
        listOf(null, "", lea.value).forEach { assertThat(reader(lea.value, it)).isEqualTo(PlatformNoticeReader.Other(null)) }
        assertThat(PlatformNoticeReader.from(lea.value, UserId("@me:example.org"), member = null)).isEqualTo(PlatformNoticeReader.Other(null))
    }

    @Test
    fun `a namesake is followed by their username, or by their whole user ID from another server`() {
        fun title(userId: String, displayName: String, isNameAmbiguous: Boolean = true, currentUserId: String = "@me:example.org") = text(
            Kind.MessageFailed,
            PlatformNoticeReader.from(userId, UserId(currentUserId), aRoomMember(UserId(userId), displayName, isNameAmbiguous = isNameAmbiguous)),
        )
        assertThat(title("@lea:example.org", "Léa")).isEqualTo("Le message de Léa (@lea) n'a pas été traité")
        assertThat(title("@arnaud.coutin:example.org", "Arnaud")).isEqualTo("Le message d'Arnaud (@arnaud.coutin) n'a pas été traité")
        assertThat(title("@lea:other.org", "Léa")).isEqualTo("Le message de Léa (@lea:other.org) n'a pas été traité")
        assertThat(title("@zoe:other.org", "Zoé", isNameAmbiguous = false)).isEqualTo("Le message de Zoé n'a pas été traité")
        // The port is part of the server.
        assertThat(title("@lea:example.org:8448", "Léa")).isEqualTo("Le message de Léa (@lea:example.org:8448) n'a pas été traité")
        assertThat(title("@lea:example.org:8448", "Léa", currentUserId = "@me:example.org:8448")).isEqualTo("Le message de Léa (@lea) n'a pas été traité")
    }

    @Test
    fun `a namesake who left the room is a member`() {
        val lea = aRoomMember(UserId("@lea:example.org"), "Léa", membership = RoomMembershipState.LEAVE, isNameAmbiguous = true)
        val member = RoomMembersState.Ready(persistentListOf(lea)).activeRoomMembers().find { it.userId == lea.userId }
        assertThat(PlatformNoticeReader.from(lea.userId.value, UserId("@me:example.org"), member)).isEqualTo(PlatformNoticeReader.Other(null))
    }

    private fun timestamp(day: Int) = LocalDateTime.of(2026, 12, day, 12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun text(
        kind: Kind,
        reader: PlatformNoticeReader,
        locale: Locale = Locale.FRENCH,
        agentName: String? = "Kimi",
        sentAt: Long = 0,
        resetTime: String? = null,
    ): String {
        val wording = wording(PlatformNoticeContent(PlatformNotice(kind), agentName, sentAt, resetTime), reader, locale)
        val context = wording.context?.let { context ->
            val name = context.spanStyles.single { it.item == nameStyle }
            context.text.replaceRange(name.start, name.end, "**${context.text.substring(name.start, name.end)}**")
        }
        return listOfNotNull(context, wording.title, wording.account, wording.detail, wording.action?.let { "[${it.label}]" }).joinToString(" | ")
    }

    private fun wording(content: PlatformNoticeContent, reader: PlatformNoticeReader, locale: Locale) =
        PlatformNoticeWording.create(content, reader, resources(locale), nameStyle)

    private fun resources(locale: Locale): Resources {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(locale) }).resources
    }

    private companion object {
        const val URL = "https://app.leveragers.com/x"
        val nameStyle = SpanStyle(fontWeight = FontWeight.SemiBold)
    }
}

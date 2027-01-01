/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appconfig

/**
 * Leveragers: switches for the Element features that "Agents by Leveragers" hides, as in the iOS app (AppSettings).
 * The code behind each switch stays in place, to keep rebases on new Element versions simple.
 */
object LeveragersConfig {
    /**
     * Whether "Invite friends to Agents" is offered on the "Start chat" screen.
     * Accounts on chat.leveragers.com are created by Leveragers: the shared link would lead to an app nobody can sign in to.
     */
    const val CAN_INVITE_FRIENDS_TO_APP = false

    /**
     * Whether "Join room by address" is offered on the "Start chat" screen.
     * Rooms on chat.leveragers.com are joined by invitation or through their space.
     */
    const val CAN_JOIN_ROOM_BY_ADDRESS = false

    /**
     * Whether polls can be created (composer menu) and their history opened (room details), as on our Element Web
     * where the poll button is hidden. Polls received from other clients are still shown and can be voted on.
     */
    const val CAN_CREATE_POLLS = false

    /**
     * Whether users can be blocked and rooms or messages reported. When false, hides "Report" in the message menu,
     * "Report room" in the room list menu and in room details, "Decline and block" for invitations (room list and invite
     * screen), "Block user" in DM details and member details, and the blocked users list in the settings.
     * True since 28/11/2026: Google Play's User Generated Content policy requires in-app reporting of content and users
     * and blocking of users, even for an app used only within one company. Reports go to the chat server's admin room.
     */
    const val ALLOWS_BLOCKING_AND_REPORTING = true

    /**
     * Whether "Invite people" is offered in the details of a direct message. It would turn the conversation with an
     * agent into a group, which the web app does not offer either. Regular rooms keep "Invite", ruled by power levels.
     */
    const val ALLOWS_INVITING_FROM_DIRECT_MESSAGES = false

    /**
     * Whether rooms and spaces can be shared ("Share" in room details and in the space menu).
     * Our rooms only open from our apps: sharing their link makes no sense.
     */
    const val ALLOWS_SHARING_ROOMS = false

    /**
     * Whether the composer warns that media captions may not show in older apps.
     * Both our web and mobile apps show captions.
     */
    const val SHOWS_MEDIA_CAPTION_WARNING = false

    /**
     * Whether the settings are simplified: no user status under the profile, no "Media upload quality" (the default
     * quality is kept), no Labs, no developer options (which Element turns on by default outside release builds, and
     * unlocks with seven taps on the version number).
     */
    const val HAS_SIMPLIFIED_SETTINGS = true

    /**
     * Whether the app always uses the light theme, as our web app. When true, the "Appearance" setting is hidden and a
     * theme chosen before is no longer applied.
     */
    const val USES_LIGHT_THEME_ONLY = true

    /**
     * Whether the app uses the palette of our Element Web theme (LeveragersColors): cream background, navy ink instead
     * of Element's green, warm grey secondary text, softer message bubbles, no green and blue gradient
     * at the bottom of the onboarding, notifications and media gallery screens. Applied to the light theme only.
     */
    const val HAS_LEVERAGERS_PALETTE = true

    /**
     * Whether the home screen is simplified: a single list of rooms, without the Chats and Spaces tabs, the filters
     * (Unread, People, Favourites…) nor the space filter.
     */
    const val HAS_SIMPLIFIED_HOME_SCREEN = true

    /**
     * Whether the home screen groups the rooms into the sections of Element Web: Invites and Favourites, then the
     * sections created on the web, Direct messages and Rooms in the order chosen on the web, then Low priority, each
     * sorted alphabetically. The rooms are those of the first space (direct messages and invites are always shown).
     */
    const val HAS_WEB_ROOM_LIST_SECTIONS = true

    /**
     * Whether the room rows of the home screen are lighter, as in the iOS app: 48dp avatars, the name in bold only when
     * there is something new, a one-line preview without the sender's name in bold, a smaller and paler time, and a
     * simple dot for unread messages.
     */
    const val HAS_LIGHT_ROOM_ROWS = true

    /**
     * Whether the room screen is softer, as in the iOS app: rounder bubbles (20dp corners, 6dp joints in a series) with
     * more padding, a smaller sender name, a paler time, a day separator without bold, a centered header capsule with
     * the room name in Sora, no shared history icon next to it, and no grey "authenticity not guaranteed" notice on the
     * messages decrypted with the keys of the backup (the other encryption warnings stay).
     */
    const val HAS_SOFTER_ROOM_SCREEN = true

    /**
     * Whether the composer is a single floating capsule holding the attachment button, the text field and the send
     * (or voice message) button, like the search of the home screen, as in the iOS app. The text formatting mode
     * keeps Element's layout.
     */
    const val HAS_FLOATING_COMPOSER = true

    /**
     * Whether, on phones, the room list is a panel under the conversation, as in the iOS app: a menu button takes the place of the back
     * button, and swiping right on the messages opens the panel. So swiping a message no longer replies to it, on any device: "Reply" stays
     * in its menu.
     */
    const val HAS_ROOM_LIST_PANEL = true

    /**
     * Whether a tap on the conversation closes the keyboard, as in other messaging apps. The gesture doesn't prevent
     * links, reactions nor long presses.
     */
    const val CLOSES_KEYBOARD_ON_TIMELINE_TAP = true

    /**
     * Whether the new identity of a room member who reset it (usually signed in again without their recovery key) is
     * accepted without the banner above the composer, which came back in every room shared with them, as on Element Web.
     * A member the user had verified still shows the critical banner. If accepting fails, the usual banner shows.
     */
    const val ACCEPTS_IDENTITY_RESETS = true

    /**
     * Whether "Copy text" in a message's menu copies the message as the user reads it rather than its Markdown source,
     * as on Element Web and in the iOS app: clean HTML for the apps that paste formatting (email) and plain text without
     * Markdown for the others (WhatsApp). A draft written in a code block becomes ordinary paragraphs.
     */
    const val COPIES_MESSAGES_AS_READ = true

    /**
     * Whether every row of the room details is separated by a divider. Element only separates its groups of rows,
     * which, with most groups holding a single row, looks like a few dividers are missing.
     */
    const val SEPARATES_EVERY_ROOM_DETAILS_ROW = true

    /**
     * Whether the sign-in screen (with the email field of [SIGNS_IN_WITH_EMAIL]) shows the brand lockup of the home screen
     * centred above an email field, as in the iOS app, rather than Element's start screen. The developer options open
     * with a long press on the version, in debug builds only.
     */
    const val HAS_BRANDED_SIGN_IN = true

    /**
     * Whether notices (`m.notice`, the agents' system messages) look like on Element Web, as in the iOS app: a short
     * one is small grey text without a bubble, a formatted one (bold or several lines) sits on a white card with a fine
     * beige border.
     */
    const val HAS_WEB_NOTICE_STYLE = true

    /**
     * Whether formatted messages look like on Element Web (config v11), as in the iOS app: underlined links, code
     * blocks on a card with their language, headings at the web's scale, separators and tables. Uses Element's
     * Compose message renderer (FeatureFlags.NewTimelineEventRenderer, on by default with this switch).
     */
    const val HAS_WEB_MESSAGE_FORMATTING = true

    /**
     * Whether "… is typing" is a bubble with the avatars of the people typing and Element Web's animated dots,
     * without the names (still read by screen readers), as in the iOS app and the Element Web config.
     */
    const val SHOWS_TYPING_BUBBLE = true

    /**
     * Whether a joined space opens its first room instead of its page, as on Element Web and in the iOS app: the
     * first room in the home screen's order, a direct message only when the space has no other room, never an invite.
     * The page stays for a space with no room or whose rooms aren't known yet.
     */
    const val OPENS_FIRST_ROOM_OF_SPACES = true

    /**
     * Whether the user can share their location (composer menu, "Location sharing" in the settings).
     * The app also does not declare the location permissions (see app/src/main/AndroidManifest.xml), so Android
     * refuses any access to the location.
     */
    const val CAN_SHARE_LOCATION = false

    /**
     * Whether the start screen opens the sign-in page of our server by itself, once, as a tap on its button would
     * (first launch, or after signing out). Not when adding an account. If the page is closed, the start screen and
     * its button stay there to try again.
     * Off since 28/11/2026: the start screen asks for the email first (see [SIGNS_IN_WITH_EMAIL]), there is no fixed
     * server to open.
     */
    const val OPENS_SIGN_IN_AUTOMATICALLY = false

    /**
     * Whether the start screen asks for the email address and "Continue" instead of Element's sign-in button. The app
     * asks our front door (FrontDoorConfig.BASE_URL) for the chat server of the address, then starts Element's own
     * sign-in on that server with the address as login hint, as a sign-in link would. The last address is remembered
     * on the device to pre-fill the field.
     */
    const val SIGNS_IN_WITH_EMAIL = true

    /**
     * Whether creating a room is simplified: the first space the user can add rooms to is selected by default, and the
     * room is open to the members of its space (invite only without a space), without the access and address options.
     * A truly public room is not offered: our web app forbids it and the server refuses it. Creating a space is unchanged.
     */
    const val HAS_SIMPLIFIED_ROOM_CREATION = true

    /**
     * Whether the app asks for full-screen notifications, which Element uses to ring for incoming calls (banner on the
     * home screen, entry in the notification settings). Agents has no calls and does not declare the permission (see
     * app/src/main/AndroidManifest.xml): Google Play only allows it for calling and alarm apps.
     */
    const val ASKS_FOR_FULL_SCREEN_NOTIFICATIONS = false

    /**
     * Public key to which the app seals a copy of every recovery key it creates, sent to our chat server so that
     * Leveragers can give the key back to its owner (RecoveryKeyEscrow.kt): P-256, uncompressed point (65 bytes),
     * base64url without padding. Its private half is only on Leveragers' hub2. Same value as
     * `leveragers_recovery_key_recipient` in our Element Web's config.json.
     * With a key, the app also sets up recovery without asking at the first sign-in that creates the account's
     * encryption identity and after "Reset identity", as our Element Web does (SilentRecoverySetup.kt).
     * Empty: no copy, no silent setup, the app behaves like Element X.
     */
    const val RECOVERY_KEY_RECIPIENT = "BC7DZZ8JpxHe0k_JRmWaGxZJPkDCnVcjen_bMnyRP6gEkl2KoD0TtIQ9K2c3SGQaEyqv2AckbzKLSI7j2Z0PL9c"

    /**
     * Whether screens offer "Learn more" links to Element's help pages (encryption, verification, key backup, history
     * visibility, digital identity reset), as in the iOS app (`AppSettings.showsElementHelpLinks`). False: the
     * sentences end without them (see `removeLinkPlaceholder`). The "Learn more" of the search stays, it opens a sheet
     * in the app.
     */
    const val SHOWS_ELEMENT_HELP_LINKS = false

    /**
     * A file is a card as on Element Web and in the iOS app (`AppSettings.hasWebFileCard`): a sheet whose coloured band
     * names its type (PDF, MD, CSV…) beside its name and size, on the canvas colour with a fine border instead of a
     * bubble, every card as wide as a full bubble. Audio files keep Element's look. False: Element's file bubble.
     */
    const val HAS_WEB_FILE_CARD = true

    /**
     * Files shown formatted in the media viewer rather than as raw text or as a file to open elsewhere, as in the iOS
     * app: Markdown with the message styles of Element Web, CSV and TSV as a table, JSON as a table or a tree, on a
     * light cream page. Files over 2 MB or not UTF-8 are shown as Element does. False: Element's viewer.
     */
    const val HAS_FORMATTED_DOCUMENTS = true

    /**
     * Every new room goes in a space, as in the iOS app: a room outside of every space is out of reach for its own
     * creator. "Create" waits for a space to be chosen (a spinner while the spaces load, a message when there is none to
     * create in), adding the room to its space is tried 3 times, and a room that still couldn't be added is left.
     * False: Element creates the room without a space. Spaces themselves are still created without one.
     */
    const val REQUIRES_A_SPACE_FOR_NEW_ROOMS = true

    /**
     * A tap on inline code in a message (a password, an identifier, a command) copies it, as on our Element Web and in
     * the iOS app (`AppSettings.copiesInlineCodeOnTap`). Inline code inside a link still opens the link, code blocks
     * keep their copy button and a long press still opens the message menu. False: a tap on inline code does nothing.
     */
    const val COPIES_INLINE_CODE_ON_TAP = true

    /**
     * The homeserver is said unreachable when the running sync gets no response for 15 s after starting or 45 s after
     * the previous one (the homeserver answers at least every 30 s), as in the iOS app (`SyncStallDetector`): a Wi-Fi
     * that no longer reaches the internet can leave the sync waiting without it ever going offline. On Wi-Fi, the
     * "Server unreachable" banner then suggests turning it off. False: only an offline sync shows the banner, with
     * Element's text.
     */
    const val ALERTS_ON_STALLED_SYNC = true

    /**
     * Whether the user can reset their own identity ("Can't confirm?" on the identity confirmation screen), as on Element
     * Web and in the iOS app (`AppSettings.offersIdentityReset`). False: without another device or the recovery key, the
     * Leveragers team helps confirm the device.
     */
    const val OFFERS_IDENTITY_RESET = false

    /**
     * Whether the app tells people about their recovery key and the backup of their keys once signed in: the banners of the
     * home screen, "Encryption" in the settings with its badge and the dot on the avatar, and the questions before signing
     * out. False: nobody ever received that key, the app sets everything up without asking (SilentRecoverySetup.kt) and
     * finishes it before signing out. Signing in with a recovery key is not concerned.
     */
    const val MENTIONS_RECOVERY_KEY = false

    /**
     * Whether the confirmation of a new device looks like on Element Web, as in the iOS app
     * (`LeveragersTheme.hasBrandedIdentityConfirmation`): the brand on top and one centred column for the choice, the
     * confirmation with another device (the request is sent at once, "Send the request again" after 45 s without an
     * answer, the symbols on a grid), the recovery key (in clear, the error under the field) and the confirmed screen.
     * The verifications requested by another device or another person keep Element's screens.
     */
    const val HAS_BRANDED_IDENTITY_CONFIRMATION = true

    /**
     * The platform's messages (an app shared, a key to add, a usage limit...) are cards, as on our Element Web and in the
     * iOS app, when they carry their facts (`com.leveragers.notice` in the message). The text of the message is still the
     * one copied, quoted, forwarded and notified. False, or without the facts: the text is shown.
     */
    const val HAS_PLATFORM_NOTICE_CARDS = true

    /**
     * The notification relay of our chat server (Sygnal), shared with the iOS app: the chat server posts there which room
     * and message to notify, never the text, and the relay asks Google (Firebase) to wake the app up. It only knows our
     * pusher app id (`BuildTimeConfig.PUSHER_APP_ID_*`); Element's relay on matrix.org only serves Element's apps.
     */
    const val PUSH_GATEWAY_URL = "https://chat.leveragers.com/_matrix/push/v1/notify"

    /**
     * Whether a message can be pinned, as in the iOS app (`AppSettings.allowsPinningMessages`). False, as on our Element
     * Web: a message which is already pinned can still be unpinned, and its banner and the list stay. The details of a room
     * only offer the pinned messages when there are some.
     */
    const val ALLOWS_PINNING_MESSAGES = false

    /**
     * A reply taller than the screen is read from its start, as on our Element Web and in the iOS app: the timeline stops
     * there instead of scrolling to its end, then nothing moves until the user scrolls. A room opens at the first unread
     * message of the latest exchange, and at the first message missed when coming back to the app.
     */
    const val READS_REPLIES_FROM_START = true

    /**
     * Whether creating a room asks which agent answers in it, as on Element Web and in the iOS app: the agents come from
     * the list our server publishes in the space, the choice goes with the event that adds the room to the space, and the
     * composer stays closed until the agent is in the room. Without that list, room creation is unchanged.
     */
    const val OFFERS_AGENT_CHOICE = true

    /**
     * How many photos can be taken one after the other, then sent together, from the screen shown before sending a photo
     * taken in a conversation, as in the iOS app. Each one is a message of its own: the gallery of Element
     * (`FeatureFlags.SendGalleryMessages`) must stay off, our server does not read it. 1: Element's screen, a single photo.
     */
    const val MAX_PHOTOS_IN_A_ROW = 10
}

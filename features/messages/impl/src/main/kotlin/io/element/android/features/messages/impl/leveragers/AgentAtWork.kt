/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.zacsweers.metro.Inject
import io.element.android.features.messages.impl.timeline.factories.event.GROUPING_TIMEOUT_MS
import io.element.android.features.messages.impl.timeline.groups.canBeGrouped
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.virtual.TimelineItemTypingNotificationModel
import io.element.android.features.messages.impl.typing.TypingNotificationState
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.StepLineService
import io.element.android.libraries.matrix.api.room.JoinedRoom
import io.element.android.libraries.matrix.api.room.roomMembers
import io.element.android.libraries.matrix.api.timeline.Timeline
import io.element.android.libraries.matrix.api.timeline.item.event.ProfileDetails
import io.element.android.libraries.matrix.api.timeline.item.event.getDisambiguatedDisplayName
import io.element.android.libraries.preferences.api.store.SessionPreferencesStore
import io.element.android.services.toolbox.api.systemclock.SystemClock
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Leveragers: while the agent of the room works, what it is doing takes the place of the people typing. Nothing changes for
 * a person whose space doesn't say so.
 */
@Inject
class AgentAtWork(
    private val room: JoinedRoom,
    private val stepLineService: StepLineService,
    private val sessionPreferencesStore: SessionPreferencesStore,
    private val systemClock: SystemClock,
) {
    private val stepLines by lazy { stepLineService.stepLines(room) }
    private var lastMessage by mutableStateOf<LastMessage?>(null)
    private var isOnScreen = false

    /** Whether the timeline has shown items since it is on screen: the first ones bring no news. */
    private var hasItems = false

    /** To be called right before the timeline shows these items: the message of the agent and its sentence are never both there. */
    fun onTimelineItems(items: List<TimelineItem>) {
        val previous = lastMessage
        val newest = LastMessage.of(items)
        lastMessage = newest
        if (!isOnScreen) return
        val isNew = hasItems && newest != null && (previous == null || newest.sentMillis > previous.sentMillis)
        if (isNew && newest.senderId == stepLines.state.value.agentId) stepLines.agentHasWritten()
        hasItems = items.isNotEmpty()
    }

    /** [typing] as it is to be shown in this room. */
    @Composable
    fun present(typing: TypingNotificationState, timelineMode: Timeline.Mode): TypingNotificationState {
        // As the people typing, only under the conversation itself.
        if (timelineMode !is Timeline.Mode.Live) return typing
        LaunchedEffect(Unit) {
            // Whoever hides the people typing isn't shown the agent either.
            sessionPreferencesStore.isRenderTypingNotificationsEnabled().collectLatest { isEnabled -> if (isEnabled) follow() }
        }
        if (!typing.renderTypingNotifications) return typing

        val state by stepLines.state.collectAsState()
        val agentId = state.agentId ?: return typing
        val membersState by room.membersStateFlow.collectAsState()
        val agentProfile = remember(agentId, membersState) {
            membersState.roomMembers()?.firstOrNull { it.userId == agentId }
                ?.let { ProfileDetails.Ready(it.displayName, it.isNameAmbiguous, it.avatarUrl, it.displayedStatus) }
                ?: ProfileDetails.Unavailable
        }
        // Asked again with each sentence: a message isn't recent for long.
        val joinsLastMessage = remember(state, lastMessage) { lastMessage?.isJoinedBy(agentId, at = systemClock.epochMillis()) == true }
        // The dots alone, not just after the agent has written: it types a moment more after its last message, and they would flash
        // below.
        val isStepShown = state.line != null || state.isWithAgentOnly && state.isAgentWorking && !state.mayBeDone
        val workingMinutes = workingMinutes(since = state.workingSince.takeIf { state.line != null })
        return typing.copy(
            typingMembers = if (isStepShown || state.isWithAgentOnly) persistentListOf() else typing.typingMembers,
            // The message of the agent comes in the place of what it is doing.
            reserveSpace = false,
            agentStep = if (isStepShown) {
                AgentStepState(
                    agentId = agentId,
                    agentProfile = agentProfile,
                    agentAvatar = AvatarData(
                        id = agentId.value,
                        name = agentProfile.getDisambiguatedDisplayName(agentId),
                        url = (agentProfile as? ProfileDetails.Ready)?.avatarUrl,
                        size = AvatarSize.TimelineSender,
                    ),
                    line = state.line,
                    workingMinutes = workingMinutes,
                    joinsLastMessage = joinsLastMessage,
                )
            } else {
                null
            },
        )
    }

    @Composable
    private fun workingMinutes(since: Long?): Int {
        var minutes by remember(since) { mutableIntStateOf(0) }
        LaunchedEffect(since) {
            while (since != null) {
                val elapsed = (systemClock.epochMillis() - since).coerceAtLeast(0).milliseconds
                minutes = elapsed.inWholeMinutes.toInt()
                delay((minutes + 1).minutes - elapsed)
            }
        }
        return minutes
    }

    /** For as long as the room is on screen. */
    private suspend fun follow() {
        val screen = Any()
        try {
            isOnScreen = true
            stepLines.setOnScreen(screen, true)
            // The first value says nobody types, whatever the truth is.
            room.roomTypingMembersFlow.drop(1).collect { stepLines.setAgentWorking(it.isNotEmpty()) }
            awaitCancellation()
        } finally {
            isOnScreen = false
            hasItems = false
            stepLines.setOnScreen(screen, false)
        }
    }
}

/** Leveragers: who wrote the last message of the timeline, and when, to know whether the next one joins it. */
internal data class LastMessage(
    val senderId: UserId,
    val sentMillis: Long,
    private val canBeJoined: Boolean,
) {
    /** The rule of `TimelineItemEventFactory.computeGroupPosition`. */
    fun isJoinedBy(senderId: UserId, at: Long): Boolean = canBeJoined && senderId == this.senderId && at - sentMillis <= GROUPING_TIMEOUT_MS

    companion object {
        /** [items]: the newest first. */
        fun of(items: List<TimelineItem>): LastMessage? {
            val newest = items.firstOrNull { (it as? TimelineItem.Virtual)?.model !is TimelineItemTypingNotificationModel }
            return (newest as? TimelineItem.Event)?.let { LastMessage(it.senderId, it.sentTimeMillis, canBeJoined = !it.canBeGrouped()) }
        }
    }
}

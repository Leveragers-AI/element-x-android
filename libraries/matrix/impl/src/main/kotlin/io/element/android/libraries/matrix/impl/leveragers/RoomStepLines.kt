/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import io.element.android.libraries.core.extensions.runCatchingExceptions
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.StepLineState
import io.element.android.libraries.matrix.api.leveragers.StepLines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.security.SecureRandom
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/**
 * Leveragers: what the agent of one room is doing, as our server says it to the devices that look at the room. All in
 * memory: the key and the sentences are never written on the device nor logged. Everything runs on the main thread.
 *
 * @param roomId the room.
 * @param me the person.
 * @param link how its agent is told and heard.
 * @param scope the scope of the session, on the main thread.
 * @param isInForeground whether the app is on screen.
 * @param mainAgent the main agent of the person, when it says that they see what their agents are doing.
 * @param now the time of the device, in milliseconds.
 */
internal class RoomStepLines(
    private val roomId: RoomId,
    private val me: UserId,
    private val link: StepLineLink,
    private val scope: CoroutineScope,
    isInForeground: Flow<Boolean>,
    private val mainAgent: suspend () -> UserId?,
    private val now: () -> Long,
) : StepLines {
    private val mutableState = MutableStateFlow(StepLineState.Unknown)
    override val state: StateFlow<StepLineState> = mutableState.asStateFlow()

    private val key = ByteArray(StepLineContract.KEY_SIZE).also { SecureRandom().nextBytes(it) }
    private val agentId get() = state.value.agentId

    private var memberIds: Set<UserId> = emptySet()
    private val screens = mutableSetOf<Any>()
    private var isAppVisible = true

    /** The last number received. */
    private var lastNumber = -1L

    /** The last number the agent's own message has replaced: only a later step comes back below it. */
    private var answeredNumber = -1L

    /** The agent is told that this device looks for as long as it runs. */
    private var following: Job? = null
    private var leaving: Job? = null
    private var listening: Job? = null
    private var observingMembers: Job? = null

    /** The time to read the sentence on screen: the next one waits for its end. */
    private var reading: Job? = null
    private var nextLine: Job? = null
    private var lineLease: Job? = null
    private var workingLease: Job? = null
    private var comingBack: Job? = null

    /** One at a time, in order: "no longer looks" must not overtake "looks". */
    private val sending = Mutex()

    init {
        isInForeground
            .onEach { isVisible ->
                if (isVisible != isAppVisible) {
                    isAppVisible = isVisible
                    follow()
                }
            }
            .launchIn(scope)
    }

    /** Whoever opens the room again reads its members again: they are empty for a moment, and the ones known are kept. */
    fun observeMembers(joinedMemberIds: Flow<Set<UserId>>) {
        observingMembers?.cancel()
        observingMembers = joinedMemberIds
            .onEach { ids ->
                val answeringIds = ids.filterNotTo(mutableSetOf(), StepLineAccounts::holdsOldMessages)
                if (ids.isNotEmpty() && answeringIds != memberIds) {
                    memberIds = answeringIds
                    mutableState.update { it.copy(isWithAgentOnly = isWithAgentOnly(it.agentId)) }
                    if (screens.isNotEmpty()) follow()
                }
            }
            .launchIn(scope)
    }

    override fun setOnScreen(screen: Any, isOnScreen: Boolean) {
        val hasChanged = if (isOnScreen) screens.add(screen) else screens.remove(screen)
        if (hasChanged) follow()
    }

    /** The server says that the sentence is over after it has sent the message: it would stay a moment below it. */
    override fun agentHasWritten() {
        answeredNumber = lastNumber
        say(null)
        mutableState.update { it.copy(mayBeDone = true) }
        comingBack?.cancel()
        comingBack = scope.launch {
            delay(StepLineContract.BACK_INTERVAL)
            mutableState.update { it.copy(mayBeDone = false) }
        }
    }

    override fun setAgentWorking(isWorking: Boolean) {
        workingLease?.cancel()
        mutableState.update {
            if (isWorking && !it.isAgentWorking) {
                it.copy(isAgentWorking = true, mayBeDone = false, workingSince = it.workingSince ?: now())
            } else {
                it.copy(isAgentWorking = isWorking).withoutFinishedJob()
            }
        }
        if (isWorking) {
            workingLease = scope.launch {
                delay(StepLineContract.LEASE)
                mutableState.update { it.copy(isAgentWorking = false).withoutFinishedJob() }
            }
        }
    }

    /**
     * Tells the agent when this device starts or stops looking, and again while it does. Off the screen it goes on a moment
     * more: who comes back finds the sentence of the moment.
     */
    private fun follow() {
        leaving?.cancel()
        when {
            !isAppVisible -> pause()
            screens.isNotEmpty() -> {
                following?.cancel()
                following = scope.launch {
                    while (true) {
                        look()
                        delay(StepLineContract.RENEW_INTERVAL)
                    }
                }
            }
            following != null || agentId != null -> leaving = scope.launch {
                delay(AWAY_INTERVAL)
                pause()
                setAgent(null)
            }
        }
    }

    /**
     * The app may be stopped, and can't receive any more. The sentence stays until its lease ends: the server says the one of
     * the moment, or that there is none, as soon as the app is back.
     */
    private fun pause() {
        following?.cancel() ?: return
        following = null
        agentId?.let { tell(it, isOn = false) }
    }

    private suspend fun look() {
        setAgent(mainAgent()?.let(::agentOf))
        agentId?.let { tell(it, isOn = true) }
    }

    /**
     * The only member of the room named as an agent of the person. An agent leaves a room it no longer answers in; with two of
     * them there, nothing tells which one answers.
     */
    private fun agentOf(mainAgent: UserId): UserId? =
        memberIds.singleOrNull { it != me && StepLineAccounts.areAgentsOfOnePerson(it, mainAgent) }

    private fun isWithAgentOnly(agentId: UserId?) = agentId != null && memberIds.size == 2

    private fun setAgent(newAgentId: UserId?) {
        val previousAgentId = agentId
        if (newAgentId == previousAgentId) return
        listening?.cancel()
        say(null)
        if (previousAgentId != null) {
            if (following != null) tell(previousAgentId, isOn = false)
            // Not when it was unknown until now: it may already be typing.
            setAgentWorking(false)
            comingBack?.cancel()
            mutableState.update { it.copy(workingSince = null, mayBeDone = false) }
        }
        mutableState.update { it.copy(agentId = newAgentId, isWithAgentOnly = isWithAgentOnly(newAgentId)) }
        if (newAgentId != null) {
            listening = link.messages().onEach(::receive).launchIn(scope)
        }
    }

    private fun tell(agentId: UserId, isOn: Boolean) {
        scope.launch {
            sending.withLock {
                // The next renewal tries again.
                runCatchingExceptions { link.watch(agentId, roomId, isOn, key) }
                    .onFailure { Timber.w(it, "Could not tell $agentId whether this device looks at room $roomId") }
            }
        }
    }

    private fun receive(message: StepLineMessage) {
        if (message.senderId != agentId) return
        val update = StepLineContract.parseLine(message.contentJson, roomId.value, key) ?: return
        if (update.n < lastNumber) return
        lastNumber = update.n
        update.isWorking?.let(::setAgentWorking)
        say(update.text.takeIf { update.n > answeredNumber })
    }

    /** A sentence waits until the current one has been read, and only the latest waits; no sentence at all takes effect at once. */
    private fun say(text: String?) {
        nextLine?.cancel()
        lineLease?.cancel()
        if (text == null) {
            reading?.cancel()
            mutableState.update { it.copy(line = null).withoutFinishedJob() }
            return
        }
        lineLease = scope.launch {
            delay(StepLineContract.LEASE)
            say(null)
        }
        when (state.value.line) {
            null -> show(text)
            text -> Unit
            else -> nextLine = scope.launch {
                reading?.join()
                show(text)
            }
        }
    }

    private fun show(text: String) {
        mutableState.update { it.copy(line = text, workingSince = it.workingSince ?: now()) }
        reading = scope.launch { delay(readingTime(text)) }
    }

    /** The typing signal may stop before the end of a long job: with a sentence on screen, it is still the same one. */
    private fun StepLineState.withoutFinishedJob() = if (isAgentWorking || line != null) this else copy(workingSince = null)

    companion object {
        /** Off the screen, the agent is still followed for that long. */
        private val AWAY_INTERVAL = 5.minutes

        /** How long a sentence stays before the next one takes its place. */
        fun readingTime(line: String): Duration = maxOf(2200, 900 + 45 * line.length).milliseconds
    }
}

/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.element.android.features.messages.impl.timeline.FocusRequestState
import io.element.android.features.messages.impl.timeline.keysInsertedAtBottom
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.libraries.matrix.api.core.UniqueId
import io.element.android.libraries.matrix.api.room.OwnReadReceipt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** The space left above the reply. */
private val REPLY_MARGIN = 12.dp

/** The timeline still follows the newest messages when only this much of the newest one is hidden. */
private val FOLLOWING_TOLERANCE = 64.dp

/** How much of the screen the messages just before the reply (the question) may take. */
private const val CONTEXT_RATIO = 0.25f

/** The heights of the items are only known once they are displayed, so finding the position takes a few passes. */
private const val MAX_PASSES = 6

/**
 * Leveragers: reads a reply taller than the screen from its start, see [ReplyStart]. The timeline stops there instead of scrolling to the end of the
 * reply, then nothing moves on its own until the user scrolls.
 *
 * The positions are the ones of a `reverseLayout` LazyColumn: they go up from the bottom of the screen.
 */
@Stable
internal class ReplyReading(
    private val listState: LazyListState,
    private val coroutineScope: CoroutineScope,
    private val density: Density,
    /** When the user stopped looking at the room, null if they are opening it. */
    private var departureMillis: Long?,
) {
    /** A message held in place: the reply being read from its start, or what the user was reading higher up. */
    private data class Hold(val id: UniqueId, val distanceToTop: Int)

    private val margin = with(density) { REPLY_MARGIN.roundToPx() }
    private val tolerance = with(density) { FOLLOWING_TOLERANCE.roundToPx() }

    private var loader: ReadReceiptLoader? = null
    private var items by mutableStateOf(emptyList<TimelineItem>(), referentialEqualityPolicy())
    private var messages: List<ReplyStart.Message> = emptyList()
    private var visibleHeight = 0

    /** The reply the timeline won't scroll past while it follows the newest messages. */
    private var start: ReplyStart? = null
    private var hold by mutableStateOf<Hold?>(null)

    /** Whether the messages just before the reply were taken into account in [hold]. */
    private var isContextKnown = true

    /** Where the top of the reply was on screen before it arrived, to move the timeline from there. */
    private var arrivalPosition: Int? = null

    private var openingReceipt: OwnReadReceipt? = null
    private var returnMillis = System.currentTimeMillis()
    private var unreadJob: Job? = null
    private var isUnreadStartKnown = false
    private var hasOpened = false
    private var isCovered = false

    /** The unread messages may start before the ones loaded so far. */
    private var mayStartEarlier = false

    private var hasMessages by mutableStateOf(false)
    private var isMoving by mutableStateOf(false)
    private var measureRequests by mutableIntStateOf(0)

    var isEnabled by mutableStateOf(false)
        private set

    /** While it's true, the timeline may still stop at the start of the unread messages: their end isn't read. */
    var isAwaitingUnread by mutableStateOf(false)
        private set

    /**
     * While it's true, the timeline is about to go to a message, for instance the one the room is marked as unread from (see [UnreadFromHere]):
     * what it shows until then isn't read. The user scrolling meanwhile ends it.
     */
    var isAwaitingFocus by mutableStateOf(false)
        private set

    private var focusRequestState: FocusRequestState = FocusRequestState.None

    /** Changes when the timeline went to a reply at once, without scrolling. */
    var placements by mutableIntStateOf(0)
        private set

    val isHolding: Boolean get() = hold != null

    val isFollowingNewest: Boolean
        get() = hold == null && isAtBottom(tolerance)

    private fun isAtBottom(tolerance: Int = 0): Boolean {
        // Only the typing notification may be below the newest event
        val newestEventIndex = items.indexOfFirst { it !is TimelineItem.Virtual }.coerceAtLeast(0)
        return listState.firstVisibleItemIndex <= newestEventIndex && listState.firstVisibleItemScrollOffset <= tolerance
    }

    /** The user scrolls, or the timeline goes somewhere else: nothing moves on its own any more. */
    fun forget() {
        start = null
        hold = null
        arrivalPosition = null
        mayStartEarlier = false
        unreadJob?.cancel()
        isUnreadStartKnown = false
        isAwaitingUnread = false
    }

    fun onLeave() {
        departureMillis = System.currentTimeMillis()
    }

    fun onReturn() {
        returnMillis = System.currentTimeMillis()
    }

    /** The conversation is covered while it's still composed, or displayed again: what arrives meanwhile is missed. */
    fun onCovered(isCovered: Boolean) {
        if (isCovered == this.isCovered) return
        this.isCovered = isCovered
        when {
            !isCovered -> onReturn()
            // Otherwise it's covered from the start: the user hasn't seen anything yet
            hasOpened -> onLeave()
        }
    }

    /** Must be called once the composition is applied, before the items are measured. */
    fun onUpdate(newItems: List<TimelineItem>, loader: ReadReceiptLoader?, focusRequestState: FocusRequestState) {
        updateAwaitingFocus(focusRequestState, isEnabled = loader != null)
        if (loader == null && isEnabled) forget()
        isEnabled = loader != null
        this.loader = loader
        if (loader == null) {
            items = newItems
            messages = emptyList()
            return
        }
        if (newItems !== items) onItemsChanged(newItems)
        hasMessages = messages.isNotEmpty()
        val isFocusing = focusRequestState !is FocusRequestState.None && (focusRequestState as? FocusRequestState.Success)?.rendered != true
        if (isFocusing) {
            forget()
        } else if (!hasOpened && isFollowingNewest) {
            loadUnreadStart()
        }
        hasOpened = true
    }

    private fun updateAwaitingFocus(newState: FocusRequestState, isEnabled: Boolean) {
        if (!isEnabled) {
            isAwaitingFocus = false
        } else if (newState != focusRequestState) {
            isAwaitingFocus = when (newState) {
                is FocusRequestState.Requested,
                is FocusRequestState.Loading -> true
                // Without an index, the message isn't in the timeline yet, or it never will be (it's in a thread, opened in another screen)
                is FocusRequestState.Success -> if (newState.isIndexed) !newState.rendered else isAwaitingFocus
                FocusRequestState.None,
                is FocusRequestState.Failure -> false
            }
        }
        focusRequestState = newState
    }

    private fun onItemsChanged(newItems: List<TimelineItem>) {
        val previousItems = items
        val previousMessages = messages
        val wasFollowingNewest = isFollowingNewest
        items = newItems
        messages = newItems.toReplyMessages()
        if (wasFollowingNewest && !listState.isScrollInProgress && keysInsertedAtBottom(previousItems, newItems).isNotEmpty()) {
            // By default the position is kept by key, which would leave the new items below the screen
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
        if (previousMessages.isEmpty() || messages.isEmpty()) return

        val previousIds = previousMessages.mapTo(HashSet()) { it.id }
        val previousEventIds = previousMessages.mapNotNullTo(HashSet()) { it.eventId }
        val latestKnownIndex = messages.indexOfLast { it.id in previousIds || it.eventId in previousEventIds }
        val newMessages = messages.drop(latestKnownIndex + 1)
        when {
            newMessages.isEmpty() -> updateEarlierStart()
            // The timeline scrolls to the messages of the user
            newMessages.last().isMine -> forget()
            !wasFollowingNewest -> holdVisibleMessage()
            else -> {
                mayStartEarlier = false
                if (latestKnownIndex == -1) {
                    // The timeline was reset, what was on screen isn't new
                    departureMillis = maxOf(departureMillis ?: 0L, previousMessages.last().sentMillis + 1)
                }
                val wereMissed = latestKnownIndex == -1 || isCovered || newMessages.any { !it.isMine && it.sentMillis < returnMillis }
                if (wereMissed || isAwaitingUnread) {
                    if (!isAwaitingUnread) loadUnreadStart()
                } else {
                    start = newMessages.fold(start) { held, message -> ReplyStart.next(held, message) }
                    arrivalPosition = positionBeforeArrival(previousMessages.last().id)
                }
            }
        }
    }

    private fun positionBeforeArrival(previousNewestId: UniqueId): Int? {
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        return visibleItems.find { it.key == start?.id }?.top
            ?: visibleItems.find { it.key == previousNewestId }?.offset
    }

    /** Older messages were loaded while the room opens, the unread ones may start there. */
    private fun updateEarlierStart() {
        if (!mayStartEarlier) return
        val earlierStart = ReplyStart.unread(messages, openingReceipt)
        mayStartEarlier = earlierStart != null && earlierStart.id == messages.first().id
        if (earlierStart != null && earlierStart.id != start?.id) {
            start = earlierStart
            hold = null
            isUnreadStartKnown = true
        }
    }

    /** Holds the first message that starts on screen when messages arrive while the user reads higher up. */
    private fun holdVisibleMessage() {
        if (hold != null || visibleHeight == 0 || listState.isScrollInProgress) return
        val top = visibleHeight + listState.layoutInfo.viewportStartOffset
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        val item = visibleItems.lastOrNull { it.top <= top } ?: visibleItems.lastOrNull() ?: return
        hold = (item.key as? UniqueId)?.let { Hold(it, top - item.top) }
    }

    /** Finds where to start reading, once the app has caught up with the server. */
    private fun loadUnreadStart() {
        val loader = loader ?: return
        unreadJob?.cancel()
        isAwaitingUnread = true
        unreadJob = coroutineScope.launch {
            val latestReceipt = loader.load()
            snapshotFlow { hasMessages }.first { it }
            // A receipt sent since then is ours, it doesn't tell what was read before
            val receipt = latestReceipt?.takeIf { it.timestamp < returnMillis } ?: openingReceipt
            openingReceipt = openingReceipt ?: receipt
            if (isFollowingNewest && (receipt != null || departureMillis != null)) {
                start = ReplyStart.unread(messages, receipt, departureMillis)
                mayStartEarlier = departureMillis == null && start != null && start?.id == messages.first().id
            }
            isUnreadStartKnown = true
            measureRequests++
        }
    }

    /**
     * Applies the rule once the items are measured.
     *
     * @return true if the position changed, so the items must be measured again.
     */
    private fun onMeasured(height: Int): Boolean {
        visibleHeight = height
        val isScrolling = isMoving || listState.isScrollInProgress
        return if (!isEnabled || height <= 0 || isScrolling) {
            false
        } else if (hold != null) {
            keepInPlace()
        } else if (start != null && (isFollowingNewest || isUnreadStartKnown)) {
            stopAtStart()
        } else {
            false
        }
    }

    private fun onPassesFinished() {
        arrivalPosition = null
        if (isUnreadStartKnown && items.isNotEmpty()) {
            isUnreadStartKnown = false
            isAwaitingUnread = false
        }
    }

    /** Stops at the start of the reply, unless everything from there fits. */
    private fun stopAtStart(): Boolean {
        val id = start?.id ?: return false
        val item = listState.layoutInfo.visibleItemsInfo.find { it.key == id }
        val top = visibleHeight + listState.layoutInfo.viewportStartOffset
        // When it isn't displayed, what's below is already taller than the screen
        if (item != null && item.top + margin <= top && isFollowingNewest) return false
        if (items.none { it.identifier() == id }) {
            start = null
            return false
        }
        // Leaves room for the messages just before, their heights are known in the next pass
        hold = Hold(id, distanceToTop = (visibleHeight * CONTEXT_RATIO).roundToInt() + margin)
        isContextKnown = false
        placements++
        return keepInPlace()
    }

    private fun keepInPlace(): Boolean {
        val held = hold ?: return false
        val index = items.indexOfFirst { it.identifier() == held.id }
        if (index == -1) {
            hold = null
            return false
        }
        val layoutInfo = listState.layoutInfo
        val top = visibleHeight + layoutInfo.viewportStartOffset
        val item = layoutInfo.visibleItemsInfo.find { it.key == held.id }
        if (item == null) {
            listState.requestScrollToItem(index)
            return true
        }
        val position = top - held.distanceToTop
        // The timeline can't go further than its ends
        val canMove = if (item.top < position) !isAtBottom() else listState.canScrollForward
        return when {
            isContextKnown && isAtBottom() && item.top <= position -> {
                // Everything from there fits now
                hold = null
                false
            }
            abs(item.top - position) > 1 && canMove -> {
                listState.requestScrollToItem(index, item.size - position)
                true
            }
            isContextKnown -> false
            else -> {
                isContextKnown = true
                val context = layoutInfo.visibleItemsInfo
                    .filter { it.index > index }
                    .takeWhile { it.top - item.top <= visibleHeight * CONTEXT_RATIO }
                    .lastOrNull()
                    ?.let { it.top - item.top }
                    ?: 0
                hold = held.copy(distanceToTop = context + margin)
                val target = top - context - margin
                val from = arrivalPosition
                if (from != null && target - from > 1) {
                    // The messages move up from where they were, straight to the start of the reply
                    listState.requestScrollToItem(index, item.size - from)
                    move(distance = target - from)
                } else {
                    listState.requestScrollToItem(index, item.size - target)
                }
                true
            }
        }
    }

    private fun move(distance: Int) {
        isMoving = true
        coroutineScope.launch {
            try {
                listState.scroll {
                    var scrolled = 0f
                    animate(0f, distance.toFloat(), animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                        scrollBy(scrolled - value)
                        scrolled = value
                    }
                }
            } catch (e: CancellationException) {
                // Interrupted by the user, or by another scroll
                forget()
                throw e
            } finally {
                isMoving = false
                measureRequests++
            }
        }
    }

    /** Forgets the reply as soon as something else scrolls the timeline: the user, or an accessibility service. */
    suspend fun forgetOnScroll() {
        snapshotFlow { listState.isScrollInProgress && !isMoving && !isScrollingToNewest }.collect {
            if (it) {
                isAwaitingFocus = false
                forget()
            }
        }
    }

    private var isScrollingToNewest by mutableStateOf(false)

    /** Runs a scroll to the newest message made to follow it, which doesn't count as the user scrolling. */
    suspend fun followNewest(scroll: suspend () -> Unit) {
        isScrollingToNewest = true
        try {
            scroll()
        } finally {
            isScrollingToNewest = false
        }
    }

    /** Must be applied to the LazyColumn, outside of anything changing the size of its viewport. */
    fun Modifier.readRepliesFromStart(topOverlay: Int): Modifier = layout { measurable, constraints ->
        measureRequests
        var placeable = measurable.measure(constraints)
        // Measuring again here corrects the position before anything is drawn. The layout info changes on each pass, so it can't be observed.
        Snapshot.withoutReadObservation {
            var passes = 0
            while (passes++ < MAX_PASSES && onMeasured(placeable.height - topOverlay)) {
                placeable = measurable.measure(constraints)
            }
            onPassesFinished()
        }
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
}

private val LazyListItemInfo.top: Int get() = offset + size

@Composable
internal fun rememberReplyReading(listState: LazyListState): ReplyReading {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val reading = rememberSaveable(
        listState,
        // When the timeline is displayed again, after another screen or a restart, what's new is what came since it was saved
        saver = Saver(
            save = { System.currentTimeMillis() },
            restore = { departureMillis -> ReplyReading(listState, coroutineScope, density, departureMillis) },
        ),
    ) {
        ReplyReading(listState, coroutineScope, density, departureMillis = null)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { reading.onLeave() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { reading.onReturn() }
    LaunchedEffect(reading) { reading.forgetOnScroll() }
    return reading
}

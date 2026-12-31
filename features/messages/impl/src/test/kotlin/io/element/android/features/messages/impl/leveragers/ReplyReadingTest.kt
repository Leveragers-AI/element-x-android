/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.messages.impl.leveragers

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bumble.appyx.navmodel.backstack.BackStack
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.features.messages.impl.MessagesFlowNode.NavTarget
import io.element.android.features.messages.impl.timeline.FocusRequestState
import io.element.android.features.messages.impl.timeline.TimelineEvent
import io.element.android.features.messages.impl.timeline.TimelineView
import io.element.android.features.messages.impl.timeline.aTimelineItemEvent
import io.element.android.features.messages.impl.timeline.aTimelineState
import io.element.android.features.messages.impl.timeline.model.NewEventState
import io.element.android.features.messages.impl.timeline.model.TimelineItem
import io.element.android.features.messages.impl.timeline.model.event.TimelineItemTextContent
import io.element.android.features.messages.impl.timeline.protection.aTimelineProtectionState
import io.element.android.libraries.architecture.overlay.Overlay
import io.element.android.libraries.architecture.overlay.operation.hide
import io.element.android.libraries.architecture.overlay.operation.show
import io.element.android.libraries.designsystem.utils.LocalUiTestMode
import io.element.android.libraries.htmlrenderer.api.DocumentNode
import io.element.android.libraries.htmlrenderer.api.ParagraphNode
import io.element.android.libraries.matrix.api.core.EventId
import io.element.android.libraries.matrix.api.room.OwnReadReceipt
import io.element.android.libraries.testtags.TestTags
import io.element.android.tests.testutils.FakeLifecycleOwner
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CompletableDeferred
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.time.Duration

private const val HEIGHT = 700
private const val MARGIN = 12

// The real heights of the texts are needed
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h800dp-mdpi")
class ReplyReadingTest : RobolectricTest() {
    private val now = System.currentTimeMillis()
    private val listState = LazyListState()
    private val lifecycleOwner = FakeLifecycleOwner(Lifecycle.State.RESUMED)
    private val reports = mutableListOf<Int>()
    private var receipt = CompletableDeferred<OwnReadReceipt?>()
    private val overlay = Overlay<NavTarget>(savedStateMap = null)
    private val backstack = BackStack<NavTarget>(NavTarget.Messages(null), savedStateMap = null)
    private var height by mutableStateOf(HEIGHT)

    // The newest item first, as in the timeline
    private var state by mutableStateOf(aTimelineState())

    @Test
    fun `a reply that fits is shown down to its end`() = runAndroidComposeUiTest {
        setTimeline()
        add("reply", lines = 3)
        assertThat(isAtBottom()).isTrue()
    }

    @Test
    fun `a reply taller than the screen stops at its start, the question above it, and nothing moves it afterwards`() = runAndroidComposeUiTest {
        setTimeline()
        add("reply", lines = 100)
        assertThat(isAtBottom()).isFalse()
        assertDistanceToTop("question", MARGIN)
        val distance = distanceToTop("reply")

        add("part 2", lines = 100, afterSeconds = 5)
        assertDistanceToTop("reply", distance)

        add("later", lines = 2, afterSeconds = 100)
        assertDistanceToTop("reply", distance)

        // The keyboard opens
        height = HEIGHT - 200
        waitForIdle()
        assertDistanceToTop("reply", distance)
    }

    @Test
    fun `the timeline only moves up to the start of the reply`() = runAndroidComposeUiTest {
        setTimeline()
        val initial = distanceToTop("question")
        mainClock.autoAdvance = false
        insert("reply", lines = 100)
        var previous = initial
        repeat(60) { frame ->
            mainClock.advanceTimeByFrame()
            val distance = distanceToTop("question")
            assertWithMessage("Frame $frame").that(distance).isAtMost(previous + 1)
            assertWithMessage("Frame $frame").that(distance).isAtLeast(MARGIN - 1)
            previous = distance
        }
        mainClock.autoAdvance = true
        waitForIdle()
        assertDistanceToTop("question", MARGIN)
    }

    @Test
    fun `a tall question doesn't stay on screen`() = runAndroidComposeUiTest {
        setTimeline(questionLines = 15)
        add("reply", lines = 100)
        assertDistanceToTop("reply", MARGIN)
    }

    @Test
    fun `the parts of a reply that fits at first are read from the first one`() = runAndroidComposeUiTest {
        setTimeline()
        add("part 1", lines = 5)
        assertThat(isAtBottom()).isTrue()
        add("part 2", lines = 100, afterSeconds = 5)
        assertDistanceToTop("question", MARGIN)
    }

    @Test
    fun `a reply that grows too tall is shown from its start, then doesn't move while it grows`() = runAndroidComposeUiTest {
        setTimeline()
        add("reply", lines = 2)
        assertThat(isAtBottom()).isTrue()
        resize("reply", lines = 100)
        waitForIdle()
        assertDistanceToTop("question", MARGIN)

        mainClock.autoAdvance = false
        resize("reply", lines = 120)
        repeat(20) { frame ->
            mainClock.advanceTimeByFrame()
            assertWithMessage("Frame $frame").that(abs(distanceToTop("question") - MARGIN)).isAtMost(1)
        }
    }

    @Test
    fun `once the user scrolls, nothing moves on its own`() = runAndroidComposeUiTest {
        setTimeline()
        add("reply", lines = 100)
        onNodeWithTag(TestTags.timeline.value).performTouchInput { swipeDown(startY = 300f, endY = 450f) }
        waitForIdle()
        val distance = distanceToTop("question")
        assertThat(distance).isGreaterThan(MARGIN + 50)

        add("part 2", lines = 100, afterSeconds = 5)
        assertDistanceToTop("question", distance)
    }

    @Test
    fun `going to the bottom forgets the reply`() = runAndroidComposeUiTest {
        setTimeline()
        add("reply", lines = 100)
        onNodeWithTag(TestTags.jumpToBottomButton.value).performClick()
        waitForIdle()
        assertThat(isAtBottom()).isTrue()
    }

    @Test
    fun `sending a message goes to the bottom`() = runAndroidComposeUiTest {
        setTimeline()
        add("reply", lines = 100)
        add("mine", lines = 1, afterSeconds = 5, isMine = true)
        assertThat(isAtBottom()).isTrue()
    }

    @Test
    fun `a room opens at its first unread message when what's unread is taller than the screen, and only that is read`() = runAndroidComposeUiTest {
        setTimeline(unread = listOf("1" to 60, "2" to 60))
        assertDistanceToTop("question", MARGIN)
        // The bottom of the screen shows the first unread message, not the newest one
        assertThat(reports.distinct()).containsExactly(1)
    }

    @Test
    fun `a room opens at the bottom when everything was read`() = runAndroidComposeUiTest {
        setTimeline(unread = listOf("1" to 60, "2" to 60), readId = "2")
        assertThat(isAtBottom()).isTrue()
        assertThat(reports).contains(0)
    }

    @Test
    fun `a room opens at the bottom when what's unread fits`() = runAndroidComposeUiTest {
        setTimeline(unread = listOf("1" to 2, "2" to 2))
        assertThat(isAtBottom()).isTrue()
    }

    @Test
    fun `just after launch, the room opens at the bottom and nothing is read until it's known what was read`() = runAndroidComposeUiTest {
        setTimeline(unread = listOf("1" to 60, "2" to 60), readId = null)
        assertThat(isAtBottom()).isTrue()
        assertThat(reports).isEmpty()

        receipt.complete(OwnReadReceipt(eventId("question"), 0L))
        waitForIdle()
        assertDistanceToTop("question", MARGIN)
    }

    @Test
    fun `when the room moves to a message, only what's shown once there is read`() = runAndroidComposeUiTest {
        // It isn't known yet what was read
        setTimeline(unread = listOf("1" to 60, "2" to 60), readId = null)
        state = state.copy(focusRequestState = FocusRequestState.Requested(eventId("old 5"), Duration.ZERO))
        waitForIdle()
        state = state.copy(focusRequestState = FocusRequestState.Loading(eventId("old 5")))
        waitForIdle()
        assertThat(reports).isEmpty()

        focusOn("old 5")
        assertThat(reports).isNotEmpty()
        // Neither the unread messages nor the question
        assertThat(reports.min()).isGreaterThan(2)
    }

    @Test
    fun `when the room moves to a message already loaded, only what's shown once there is read`() = runAndroidComposeUiTest {
        setTimeline(unread = listOf("1" to 60, "2" to 60), readId = null)
        focusOn("old 5")
        assertThat(reports).isNotEmpty()
        assertThat(reports.min()).isGreaterThan(2)
    }

    @Test
    fun `what the user scrolls to while the message is loading is read`() = runAndroidComposeUiTest {
        setTimeline(unread = listOf("1" to 60, "2" to 60), readId = null)
        state = state.copy(focusRequestState = FocusRequestState.Loading(eventId("elsewhere")))
        waitForIdle()
        assertThat(reports).isEmpty()
        onNodeWithTag(TestTags.timeline.value).performTouchInput { swipeDown(startY = 300f, endY = 450f) }
        waitForIdle()
        assertThat(reports).isNotEmpty()
    }

    @Test
    fun `back in the app, the timeline stops at the first message missed`() = runAndroidComposeUiTest {
        setTimeline()
        lifecycleOwner.givenState(Lifecycle.State.CREATED)
        waitForIdle()
        Thread.sleep(20)
        val missedMillis = System.currentTimeMillis()
        Thread.sleep(20)
        lifecycleOwner.givenState(Lifecycle.State.RESUMED)
        waitForIdle()
        insert("missed 1", lines = 40, sentMillis = missedMillis)
        insert("missed 2", lines = 40, sentMillis = missedMillis + 1)
        waitForIdle()
        assertDistanceToTop("question", MARGIN)
    }

    @Test
    fun `once uncovered, the timeline is at the first message missed`() = runAndroidComposeUiTest {
        setTimeline()
        overlay.show(NavTarget.AvatarPreview("name", "url"))
        waitForIdle()
        // Too far apart to be one reply, and each of them fits
        add("missed 1", lines = 20)
        add("missed 2", lines = 20, afterSeconds = 100)
        assertDistanceToTop("question", MARGIN)

        overlay.hide()
        waitForIdle()
        assertDistanceToTop("question", MARGIN)
        // The second message isn't read down to its end
        assertThat(isAtBottom()).isFalse()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setTimeline(
        questionLines: Int = 2,
        unread: List<Pair<String, Int>> = emptyList(),
        readId: String? = "question",
    ) {
        readId?.let { receipt.complete(OwnReadReceipt(eventId(it), 0L)) }
        val items = unread.asReversed().map { (id, lines) -> item(id, lines, now - 1_000) } +
            item("question", questionLines, now - 3_600_000) +
            List(20) { item("old $it", 7, now - 7_200_000) }
        state = aTimelineState(
            timelineItems = items.toImmutableList(),
            focusedEventIndex = -1,
            areTimelineAnimationsEnabled = true,
            useNewTimelineEventRenderer = true,
            readReceiptLoader = { receipt.await() },
            eventSink = { event ->
                when (event) {
                    is TimelineEvent.OnScrollFinished -> reports.add(event.firstIndex)
                    TimelineEvent.OnFocusEventRender -> {
                        val focusRequestState = state.focusRequestState as FocusRequestState.Success
                        state = state.copy(focusRequestState = focusRequestState.copy(rendered = true))
                    }
                    else -> Unit
                }
            },
        )
        setSafeContent(clearAndroidUiDispatcher = true) {
            // The texts are skipped in the UI test mode because of the native views, which aren't used here
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner, LocalUiTestMode provides false) {
                ConversationCover(overlay, backstack, onHiddenChange = {}) {
                    TimelineView(
                        state = state,
                        timelineProtectionState = aTimelineProtectionState(),
                        onUserDataClick = {},
                        onLinkClick = {},
                        onContentClick = {},
                        onMessageLongClick = {},
                        onSwipeToReply = {},
                        onReactionClick = { _, _ -> },
                        onReactionLongClick = { _, _ -> },
                        onMoreReactionsClick = {},
                        onReadReceiptClick = {},
                        onGalleryItemClick = { _, _ -> },
                        onJoinCallClick = {},
                        lazyListState = listState,
                        modifier = Modifier.height(height.dp),
                    )
                }
            }
        }
        waitForIdle()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.add(id: String, lines: Int, afterSeconds: Int = 1, isMine: Boolean = false) {
        insert(id, lines, now + 60_000 + afterSeconds * 1_000, isMine)
        waitForIdle()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.focusOn(id: String) {
        val index = state.timelineItems.indexOfFirst { it is TimelineItem.Event && it.eventId == eventId(id) }
        state = state.copy(focusRequestState = FocusRequestState.Success(eventId(id), index))
        waitForIdle()
    }

    private fun insert(id: String, lines: Int, sentMillis: Long = now + 60_000, isMine: Boolean = false) {
        state = state.copy(
            timelineItems = (listOf(item(id, lines, sentMillis, isMine)) + state.timelineItems).toImmutableList(),
            newEventState = if (isMine) NewEventState.FromMe else NewEventState.FromOther,
        )
    }

    private fun resize(id: String, lines: Int) {
        state = state.copy(
            timelineItems = state.timelineItems.map {
                if (it is TimelineItem.Event && it.eventId == eventId(id)) it.copy(content = content(lines)) else it
            }.toImmutableList()
        )
    }

    private fun item(id: String, lines: Int, sentMillis: Long, isMine: Boolean = false) =
        aTimelineItemEvent(eventId = eventId(id), content = content(lines), sentTimeMillis = sentMillis, isMine = isMine)

    // Rendered by Compose: the heights of the native text views aren't simulated
    private fun content(lines: Int) = List(lines) { "Line" }.joinToString("\n").let { body ->
        TimelineItemTextContent(
            body = body,
            htmlDocument = null,
            formattedBody = body,
            isEdited = false,
            messageTree = DocumentNode(persistentListOf(ParagraphNode(AnnotatedString(body)))),
        )
    }

    private fun eventId(id: String) = EventId("\$${id.replace(' ', '_')}")

    private fun isAtBottom() = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0

    /** The space between the top of the timeline and the given message. */
    private fun distanceToTop(id: String): Int {
        val key = state.timelineItems.first { it is TimelineItem.Event && it.eventId == eventId(id) }.identifier()
        val item = listState.layoutInfo.visibleItemsInfo.first { it.key == key }
        return height + listState.layoutInfo.viewportStartOffset - item.offset - item.size
    }

    private fun assertDistanceToTop(id: String, expected: Int) {
        assertWithMessage("Distance to the top of $id").that(abs(distanceToTop(id) - expected)).isAtMost(1)
    }
}

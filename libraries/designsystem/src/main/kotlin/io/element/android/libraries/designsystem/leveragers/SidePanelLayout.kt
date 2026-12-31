/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.leveragers

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.androidutils.ui.hideKeyboard
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** From this width on, there is no panel. */
val SIDE_PANEL_MAX_SCREEN_WIDTH = 600.dp

private val maxPanelWidth = 380.dp
private val cardRadius = 32.dp

/** A drag is horizontal when it goes this much further sideways than up or down. */
private const val HORIZONTAL_RATIO = 1.2f

@Stable
class SidePanelScope internal constructor(
    private val sidePanel: SidePanel,
    private val offset: Animatable<Float, *>,
    val panelWidth: Dp,
    private val panelWidthPx: Float,
) {
    /** Whether a part of the panel can be seen beside the conversation. */
    val isPanelVisible by derivedStateOf { sidePanel.isOpen || sidePanel.dragTranslation != null || offset.value > 0f }

    private val progress get() = offset.value / panelWidthPx

    internal suspend fun followPanel() {
        snapshotFlow { sidePanel.isOpen to sidePanel.dragTranslation }.collectLatest { (isOpen, dragTranslation) ->
            val settledOffset = if (isOpen) panelWidthPx else 0f
            if (dragTranslation != null) {
                offset.snapTo((settledOffset + dragTranslation * panelWidthPx / panelWidth.value).coerceIn(0f, panelWidthPx))
            } else {
                offset.animateTo(settledOffset, spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = 0.5f))
            }
        }
    }

    /** The room list, under the conversation. */
    @Composable
    fun Panel(isFullWidth: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val direction = LocalLayoutDirection.current.sign
        Box(
            modifier = modifier
                .fillMaxHeight()
                .then(if (isFullWidth) Modifier.fillMaxSize() else Modifier.width(panelWidth))
                .graphicsLayer { translationX = if (isFullWidth) 0f else (progress - 1) * direction * 40.dp.toPx() }
        ) {
            content()
        }
    }

    /** The conversation, which slides aside. */
    @Composable
    fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(topStart = cardRadius, bottomStart = cardRadius)
        // The content stays at the same place whether the panel is shown or not, to keep its state.
        Box(
            modifier = modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .graphicsLayer {
                    if (isPanelVisible) {
                        this.shape = shape
                        clip = true
                        shadowElevation = 12.dp.toPx() * progress
                    }
                }
                // Behind the system bars too, where the shadow would show through.
                .background(ElementTheme.colors.bgCanvasDefault)
                .then(
                    if (sidePanel.isOpen) {
                        // The keyboard of the panel doesn't push the conversation.
                        Modifier.consumeWindowInsets(WindowInsets.ime)
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
            if (isPanelVisible) {
                Veil(Modifier.border(0.5.dp, ElementTheme.colors.borderDisabled, shape))
            }
        }
    }

    /** Fades the conversation while the panel is open, a tap on it closes the panel. For TalkBack, it is a button hiding what it covers. */
    @Composable
    private fun BoxScope.Veil(modifier: Modifier = Modifier) {
        val color = ElementTheme.colors.bgCanvasDefault
        val closeLabel = stringResource(CommonStrings.action_close)
        Box(
            modifier = modifier
                .matchParentSize()
                .drawBehind { drawRect(color, alpha = 0.6f * progress) }
                .pointerInput(sidePanel) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (!sidePanel.isOpen) return@awaitEachGesture
                        // The conversation under the veil doesn't get anything.
                        down.consume()
                        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                        up.consume()
                        sidePanel.close()
                    }
                }
                .clearAndSetSemantics {
                    if (sidePanel.isOpen) {
                        contentDescription = closeLabel
                        role = Role.Button
                        onClick {
                            sidePanel.close()
                            true
                        }
                    }
                }
        )
    }
}

/**
 * Leveragers: shows the room list beside the conversation, which is pushed towards the end and stays partly visible.
 *
 * @param sidePanel the panel.
 * @param isEnabled whether there is a conversation on screen.
 * @param modifier the modifier.
 * @param content the room list in [SidePanelScope.Panel], and the conversation in [SidePanelScope.Card].
 */
@Composable
fun SidePanelLayout(
    sidePanel: SidePanel,
    isEnabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable SidePanelScope.() -> Unit,
) {
    val offset = remember(sidePanel) { Animatable(0f) }
    val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault)
            .onPlaced { coordinates[0] = it }
            .sidePanelGesture(
                sidePanel = sidePanel,
                isEnabled = isEnabled,
                direction = LocalLayoutDirection.current.sign,
                positionInWindow = { coordinates[0]?.takeIf { it.isAttached }?.positionInWindow() },
            )
    ) {
        val panelWidth = min(maxWidth.value * 0.86f, maxPanelWidth.value).dp
        val panelWidthPx = with(LocalDensity.current) { panelWidth.toPx() }
        val scope = remember(sidePanel, offset, panelWidth, panelWidthPx) { SidePanelScope(sidePanel, offset, panelWidth, panelWidthPx) }
        LaunchedEffect(scope) { scope.followPanel() }

        // The panel doesn't open over the keyboard of the conversation, and takes its own away when closing.
        val view = LocalView.current
        val focusManager = LocalFocusManager.current
        // Derived, for the screen not to be composed again each time the finger moves.
        val isMoving by remember(sidePanel) { derivedStateOf { sidePanel.isOpen || sidePanel.dragTranslation != null } }
        LaunchedEffect(isMoving) {
            if (isMoving || scope.isPanelVisible) {
                view.hideKeyboard()
                focusManager.clearFocus()
            }
        }

        // Registered before the back handlers of the panel, which come first: they close its search.
        if (scope.isPanelVisible && isEnabled) {
            BackHandler(enabled = sidePanel.isOpen) { sidePanel.close() }
        }
        scope.content()
    }
}

/** The sign of a movement towards the end, where the panel pushes the conversation. */
private val LayoutDirection.sign get() = if (this == LayoutDirection.Rtl) -1 else 1

/** Opens the panel by swiping towards the end anywhere on this. */
@Composable
fun Modifier.opensSidePanelOnSwipe(sidePanel: SidePanel?): Modifier {
    if (sidePanel == null) return this
    DisposableEffect(sidePanel) {
        onDispose { sidePanel.swipeArea = null }
    }
    return onGloballyPositioned { sidePanel.swipeArea = it.boundsInWindow() }
}

/**
 * A horizontal drag moving the conversation, which leaves the vertical ones to the lists. It is on the container and not on the
 * conversation, which moves along with the finger.
 */
private fun Modifier.sidePanelGesture(
    sidePanel: SidePanel,
    isEnabled: Boolean,
    direction: Int,
    positionInWindow: () -> Offset?,
): Modifier = if (!isEnabled) {
    this
} else {
    pointerInput(sidePanel, direction) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!sidePanel.isOpen) {
                val position = positionInWindow() ?: return@awaitEachGesture
                if (sidePanel.swipeArea?.contains(position + down.position) != true) return@awaitEachGesture
            }
            val start = awaitHorizontalDrag(down) { distance -> sidePanel.isOpen || distance * direction > 0 } ?: return@awaitEachGesture
            val velocityTracker = VelocityTracker()
            velocityTracker.addPointerInputChange(start)
            start.consume()
            var translation = 0f
            var hasEnded = false
            try {
                sidePanel.drag(0f)
                while (!hasEnded) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    velocityTracker.addPointerInputChange(change)
                    if (change.changedToUp()) {
                        sidePanel.endDrag(velocityTracker.calculateVelocity().x * direction / density)
                        hasEnded = true
                    } else if (!change.pressed) {
                        // Taken over by the system, for going back or changing apps: there is no other event.
                        break
                    } else {
                        translation += change.positionChange().x * direction
                        sidePanel.drag(translation / density)
                    }
                    change.consume()
                }
            } finally {
                if (!hasEnded) sidePanel.cancelDrag()
            }
        }
    }
}

/** Waits for the finger to go sideways, or returns null if it does something else, such as scrolling or a long press. */
private suspend fun AwaitPointerEventScope.awaitHorizontalDrag(down: PointerInputChange, isExpected: (Float) -> Boolean): PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return null
        if (event.changes.size > 1 || change.isConsumed || change.changedToUp()) return null
        val distance = change.position - down.position
        if (distance.getDistance() > viewConfiguration.touchSlop) {
            return change.takeIf { abs(distance.x) > abs(distance.y) * HORIZONTAL_RATIO && isExpected(distance.x) }
        }
    }
}

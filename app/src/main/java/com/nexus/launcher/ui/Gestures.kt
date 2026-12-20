package com.nexus.launcher.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max

/**
 * Tap / long-press / drag for one icon.
 *
 * - A finger that moves before the long-press timeout is NOT a long press: the gesture is released so
 *   parents can scroll or swipe.
 * - After a long press the finger either stays still (onLongPressRelease, used to open the menu) or moves
 *   (a drag with root-space positions).
 */
@Composable
internal fun Modifier.pressAndDrag(
    key: Any?,
    onTap: () -> Unit,
    onLongPress: () -> Unit = {},
    onLongPressRelease: () -> Unit = {},
    onDragStart: (Offset) -> Unit = {},
    onDrag: (Offset) -> Unit = {},
    onDragEnd: (Offset) -> Unit = {},
    onDragCancel: () -> Unit = {},
    blocked: () -> Boolean = { false },
): Modifier {
    val haptic = LocalHapticFeedback.current
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentTap by rememberUpdatedState(onTap)
    val currentLong by rememberUpdatedState(onLongPress)
    val currentRelease by rememberUpdatedState(onLongPressRelease)
    val currentStart by rememberUpdatedState(onDragStart)
    val currentDrag by rememberUpdatedState(onDrag)
    val currentEnd by rememberUpdatedState(onDragEnd)
    val currentCancel by rememberUpdatedState(onDragCancel)
    val currentBlocked by rememberUpdatedState(blocked)
    return this
        .onGloballyPositioned { coords = it }
        .pointerInput(key) {
            fun toRoot(p: Offset): Offset {
                val c = coords
                return if (c != null && c.isAttached) c.localToRoot(p) else p
            }
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                // A touch that lands on a list that is still scrolling only stops it: no tap, no long press.
                if (currentBlocked()) return@awaitEachGesture
                val slop = viewConfiguration.touchSlop
                var outcome = 0 // 0 = long press, 1 = tap, 2 = cancelled (moved / consumed by a parent)
                withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    var running = true
                    while (running) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || change.isConsumed) {
                            outcome = 2
                            running = false
                        } else if (change.changedToUpIgnoreConsumed()) {
                            change.consume()
                            outcome = 1
                            running = false
                        } else if ((change.position - down.position).getDistance() > slop) {
                            outcome = 2
                            running = false
                        }
                    }
                    true
                }
                when (outcome) {
                    1 -> currentTap()
                    0 -> {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentLong()
                        var dragging = false
                        var running = true
                        while (running) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null) {
                                if (dragging) currentCancel()
                                running = false
                            } else if (change.changedToUpIgnoreConsumed()) {
                                change.consume()
                                if (dragging) currentEnd(toRoot(change.position)) else currentRelease()
                                running = false
                            } else {
                                if (!dragging && (change.position - down.position).getDistance() > slop) {
                                    dragging = true
                                    currentStart(toRoot(change.position))
                                }
                                if (dragging) currentDrag(toRoot(change.position))
                                change.consume()
                            }
                        }
                    }
                }
            }
        }
}

/**
 * Horizontal page swipe. Watches the gesture before the children (Initial pass) and, once it is clearly
 * horizontal, consumes it so icons underneath never mistake it for a tap or a long press.
 * onSwipeLeft = finger moved right-to-left, onSwipeRight = left-to-right.
 */
@Composable
internal fun Modifier.horizontalPageSwipe(
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
): Modifier {
    val left by rememberUpdatedState(onSwipeLeft)
    val right by rememberUpdatedState(onSwipeRight)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            val threshold = 56.dp.toPx()
            val timeoutMs = viewConfiguration.longPressTimeoutMillis
            var totalX = 0f
            var totalY = 0f
            var horizontal = false
            var fired = false
            var running = true
            while (running) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || change.changedToUpIgnoreConsumed()) {
                    running = false
                } else {
                    val delta = change.positionChange()
                    totalX += delta.x
                    totalY += delta.y
                    if (!horizontal) {
                        if (change.uptimeMillis - down.uptimeMillis > timeoutMs) {
                            running = false
                        } else if (abs(totalY) > slop && abs(totalY) >= abs(totalX)) {
                            running = false
                        } else if (abs(totalX) > slop * 1.5f && abs(totalX) > abs(totalY) * 1.5f) {
                            horizontal = true
                        }
                    }
                    if (horizontal) {
                        change.consume()
                        if (!fired && abs(totalX) > threshold) {
                            fired = true
                            if (totalX < 0f) left() else right()
                        }
                    }
                }
            }
        }
    }
}

/** Upward swipe (used on the Dock). Consumes the gesture so the icons under the finger do nothing. */
@Composable
internal fun Modifier.swipeUp(onSwipeUp: () -> Unit): Modifier {
    val action by rememberUpdatedState(onSwipeUp)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            val threshold = 28.dp.toPx()
            val timeoutMs = viewConfiguration.longPressTimeoutMillis
            var totalX = 0f
            var totalY = 0f
            var vertical = false
            var fired = false
            var running = true
            while (running) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || change.changedToUpIgnoreConsumed()) {
                    running = false
                } else {
                    val delta = change.positionChange()
                    totalX += delta.x
                    totalY += delta.y
                    if (!vertical) {
                        if (change.uptimeMillis - down.uptimeMillis > timeoutMs) {
                            running = false
                        } else if (abs(totalX) > slop && abs(totalX) > abs(totalY)) {
                            running = false
                        } else if (totalY > slop) {
                            running = false
                        } else if (-totalY > slop * 1.5f && -totalY > abs(totalX) * 1.2f) {
                            vertical = true
                        }
                    }
                    if (vertical) {
                        change.consume()
                        if (!fired && -totalY > threshold) {
                            fired = true
                            action()
                        }
                    }
                }
            }
        }
    }
}

/**
 * Pull-down-to-close for a panel. canStart decides (from the finger's local position) whether this gesture
 * may close the panel, e.g. only when the list is scrolled to its top.
 */
@Composable
internal fun Modifier.pullDownToClose(
    canStart: (Offset) -> Boolean,
    onPull: (Float) -> Unit,
    onRelease: (Float, Float) -> Unit,
): Modifier {
    val start by rememberUpdatedState(canStart)
    val pull by rememberUpdatedState(onPull)
    val release by rememberUpdatedState(onRelease)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slop = viewConfiguration.touchSlop
            val timeoutMs = viewConfiguration.longPressTimeoutMillis
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            var totalX = 0f
            var totalY = 0f
            var engaged = false
            var running = start(down.position)
            while (running) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    if (engaged) release(0f, 0f)
                    running = false
                } else if (change.changedToUpIgnoreConsumed()) {
                    if (engaged) release(max(0f, totalY - slop), tracker.calculateVelocity().y)
                    running = false
                } else {
                    val delta = change.positionChange()
                    totalX += delta.x
                    totalY += delta.y
                    tracker.addPosition(change.uptimeMillis, change.position)
                    if (!engaged) {
                        if (change.uptimeMillis - down.uptimeMillis > timeoutMs) {
                            running = false
                        } else if (totalY < -slop || (abs(totalX) > slop * 2f && abs(totalX) > abs(totalY))) {
                            running = false
                        } else if (totalY > slop && totalY > abs(totalX)) {
                            engaged = true
                        }
                    }
                    if (engaged) {
                        change.consume()
                        pull(max(0f, totalY - slop))
                    }
                }
            }
        }
    }
}

/** Swallows taps so they do not fall through to a scrim underneath. */
internal fun Modifier.blockTouches(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/** Two fingers moving together (a pinch-in) close the window. Watches in the Initial pass and consumes nothing. */
@Composable
internal fun Modifier.pinchToClose(onClose: () -> Unit): Modifier {
    val action by rememberUpdatedState(onClose)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var zoom = 1f
            var fired = false
            var running = true
            while (running) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.count { it.pressed }
                if (pressed == 0) {
                    running = false
                } else if (!fired && pressed >= 2) {
                    zoom *= event.calculateZoom()
                    if (zoom < 0.78f) {
                        fired = true
                        action()
                    }
                }
            }
        }
    }
}

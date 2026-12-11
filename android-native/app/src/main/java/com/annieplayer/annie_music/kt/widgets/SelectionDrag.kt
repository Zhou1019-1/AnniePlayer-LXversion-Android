package com.annieplayer.annie_music.kt.widgets

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

internal class SelectionDragEntry {
    var bounds: Rect = Rect.Zero
    var checked: Boolean = false
    var toggle: () -> Unit = {}
}

internal data class SelectionBand(val top: Float, val bottom: Float)

internal class SelectionBottomEdge {
    var px: Float? = null
}

internal val LocalSelectionBottomEdge = staticCompositionLocalOf { SelectionBottomEdge() }

internal class ReorderSlot(var index: Int = -1, var bounds: Rect = Rect.Zero)

internal class ReorderBridge {
    var onStart: (index: Int, pointerY: Float) -> Unit = { _, _ -> }
    var onMove: (pointerY: Float) -> Unit = {}
    var onScroll: (consumed: Float) -> Unit = {}
    var onEnd: () -> Unit = {}
    var scrollBy: (Float) -> Float = { 0f }
    var topEdge: () -> Float = { 0f }
    var bottomEdge: () -> Float = { 0f }
}

internal class SelectionDragRegistry {
    private val entries = ArrayList<SelectionDragEntry>()
    private val scrollOwner: Any? get() = null

    private val slots = LinkedHashMap<Any, ReorderSlot>()
    var reorder: ReorderBridge? = null

    private var scrollTarget: Any? = null
    private var scrollBy: ((Float) -> Float)? = null

    fun attach(entry: SelectionDragEntry) {
        if (!entries.contains(entry)) entries.add(entry)
    }

    fun detach(entry: SelectionDragEntry) {
        entries.remove(entry)
    }

    fun attachSlot(owner: Any, index: Int, rect: Rect) {
        val slot = slots[owner] ?: ReorderSlot().also { slots[owner] = it }
        slot.index = index
        slot.bounds = rect
    }

    fun detachSlot(owner: Any) {
        slots.remove(owner)
    }

    fun slotAt(x: Float, y: Float): ReorderSlot? {
        for (slot in slots.values) {
            val bounds = slot.bounds
            if (bounds.height <= 0f) continue
            if (x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom) {
                return slot
            }
        }
        return null
    }

    fun attachScroll(owner: Any, scroll: (Float) -> Float) {
        scrollTarget = owner
        scrollBy = scroll
    }

    fun detachScroll(owner: Any) {
        if (scrollTarget === owner) {
            scrollTarget = null
            scrollBy = null
        }
    }

    fun scrollByDelta(delta: Float): Float? = scrollBy?.invoke(delta)

    fun entryAt(y: Float): SelectionDragEntry? {
        for (entry in entries) {
            val bounds = entry.bounds
            if (bounds.height <= 0f) continue
            if (y >= bounds.top && y < bounds.bottom) return entry
        }
        return null
    }

    fun entryAt(x: Float, y: Float): SelectionDragEntry? {
        for (entry in entries) {
            val bounds = entry.bounds
            if (bounds.height <= 0f) continue
            if (x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom) {
                return entry
            }
        }
        return null
    }

    fun nearestEntry(y: Float): SelectionDragEntry? {
        var best: SelectionDragEntry? = null
        var bestDistance = Float.MAX_VALUE
        for (entry in entries) {
            val bounds = entry.bounds
            if (bounds.height <= 0f) continue
            val distance = when {
                y < bounds.top -> bounds.top - y
                y > bounds.bottom -> y - bounds.bottom
                else -> 0f
            }
            if (distance < bestDistance) {
                bestDistance = distance
                best = entry
            }
        }
        return best
    }

    fun band(): SelectionBand? {
        var top = Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (entry in entries) {
            val bounds = entry.bounds
            if (bounds.height <= 0f) continue
            if (bounds.top < top) top = bounds.top
            if (bounds.bottom > bottom) bottom = bounds.bottom
        }
        return if (bottom > top) SelectionBand(top, bottom) else null
    }
}

internal val LocalSelectionDragRegistry = staticCompositionLocalOf<SelectionDragRegistry?> { null }

@Composable
internal fun SelectionDragScope(content: @Composable () -> Unit) {
    val registry = remember { SelectionDragRegistry() }
    val bottomEdge = LocalSelectionBottomEdge.current
    val haptics = LocalHapticFeedback.current
    CompositionLocalProvider(LocalSelectionDragRegistry provides registry) {
        Box(modifier = Modifier.fillMaxSize().selectionDragHost(registry, haptics, bottomEdge)) {
            content()
        }
    }
}

@Composable
internal fun SelectionScrollTarget(state: LazyListState) {
    val registry = LocalSelectionDragRegistry.current ?: return
    DisposableEffect(registry, state) {
        registry.attachScroll(state) { delta -> state.dispatchRawDelta(delta) }
        onDispose { registry.detachScroll(state) }
    }
}

@Composable
internal fun SelectionCheckBoxTarget(
    entry: SelectionDragEntry,
    checked: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val registry = LocalSelectionDragRegistry.current
    if (registry != null && enabled) {
        SideEffect {
            entry.checked = checked
            entry.toggle = onToggle
            registry.attach(entry)
        }
        DisposableEffect(registry, entry) {
            onDispose { registry.detach(entry) }
        }
    }
}

internal class SelectionRow(
    val entry: SelectionDragEntry,
    val tap: () -> Unit,
)

@Composable
internal fun rememberSelectionRow(
    selecting: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
): SelectionRow {
    val haptics = LocalHapticFeedback.current
    val registry = LocalSelectionDragRegistry.current
    val entry = remember { SelectionDragEntry() }
    if (registry != null && selecting) {
        SideEffect {
            entry.checked = selected
            entry.toggle = onToggle
            registry.attach(entry)
        }
        DisposableEffect(registry, entry) {
            onDispose { registry.detach(entry) }
        }
    }
    return SelectionRow(
        entry = entry,
        tap = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onToggle()
        },
    )
}

internal fun Modifier.selectionEntryBounds(entry: SelectionDragEntry): Modifier =
    onGloballyPositioned { entry.bounds = it.boundsInRoot() }

private val BrushFlipSlop = 8.dp
private val EdgeRampUp = 120.dp
private val EdgeRampDown = 64.dp
private val MaxScrollSpeed = 2000.dp
private val ReorderEdgeZone = 72.dp
private val ReorderScrollSpeed = 900.dp
private const val ScrollTickMs = 16L
private const val MaxFrameSeconds = 0.05f

internal class SelectionDragLogic(
    private val self: SelectionDragEntry,
    private val registry: SelectionDragRegistry,
    private val haptics: HapticFeedback,
    private val flipSlopPx: Float,
) {
    private val applied = HashMap<SelectionDragEntry, Boolean>()
    private var initial = false
    private var downBrush = false
    private var upBrush = false
    private var dir = 0
    private var extremeY = 0f
    private var lastY = 0f
    private var anchorPending = false

    fun start(rootY: Float) {
        initial = self.checked
        downBrush = !initial
        upBrush = initial
        dir = 0
        lastY = rootY
        extremeY = rootY
        anchorPending = true
        applied.clear()
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun drag(rootY: Float) {
        val dy = rootY - lastY
        lastY = rootY
        if (dy != 0f) {
            val sign = if (dy > 0f) 1 else -1
            if (dir == 0) {
                if (abs(rootY - extremeY) >= flipSlopPx) {
                    dir = sign
                    extremeY = rootY
                    if (sign > 0) {
                        downBrush = !initial
                        upBrush = initial
                    } else {
                        upBrush = !initial
                        downBrush = initial
                    }
                }
            } else if (sign == dir) {
                extremeY = rootY
            } else if ((rootY - extremeY) * dir <= -flipSlopPx) {
                val turnY = extremeY
                dir = sign
                extremeY = rootY
                registry.entryAt(turnY)?.let(::paint)
            }
        }
        if (anchorPending) {
            anchorPending = false
            paint(self)
        }
        repaint(rootY)
    }

    fun repaint(rootY: Float) {
        val entry = registry.entryAt(rootY) ?: registry.nearestEntry(rootY)
        entry?.let(::paint)
    }

    fun stop() {
        applied.clear()
        anchorPending = false
        dir = 0
    }

    private fun paint(entry: SelectionDragEntry) {
        val brush = if (dir >= 0) downBrush else upBrush
        if ((applied[entry] ?: entry.checked) == brush) return
        applied[entry] = brush
        entry.toggle()
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}

internal fun Modifier.selectionDragHost(
    registry: SelectionDragRegistry,
    haptics: HapticFeedback,
    bottomEdge: SelectionBottomEdge,
): Modifier = pointerInput(registry, haptics) {
    val flipSlop = BrushFlipSlop.toPx()
    val rampUp = EdgeRampUp.toPx()
    val rampDown = EdgeRampDown.toPx()
    val maxSpeed = MaxScrollSpeed.toPx()

    coroutineScope {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val dragging = registry.reorder
            val slot = if (dragging != null) registry.slotAt(down.position.x, down.position.y) else null
            if (dragging != null && slot != null) {
                if (!awaitLongPress(down)) return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                dragging.onStart(slot.index, down.position.y)
                var pointerY = down.position.y
                val ticker = launch {
                    while (isActive) {
                        delay(ScrollTickMs)
                        val top = dragging.topEdge()
                        val bottom = dragging.bottomEdge()
                        val delta = when {
                            pointerY < top ->
                                -ReorderScrollSpeed.toPx() * 0.016f *
                                    ((top - pointerY) / ReorderEdgeZone.toPx()).coerceIn(0f, 1f)
                            pointerY > bottom ->
                                ReorderScrollSpeed.toPx() * 0.016f *
                                    ((pointerY - bottom) / ReorderEdgeZone.toPx()).coerceIn(0f, 1f)
                            else -> 0f
                        }
                        if (delta == 0f) continue
                        val consumed = dragging.scrollBy(delta)
                        if (consumed != 0f) dragging.onScroll(consumed)
                    }
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        pointerY = change.position.y
                        dragging.onMove(pointerY)
                    }
                } finally {
                    ticker.cancel()
                    dragging.onEnd()
                }
                return@awaitEachGesture
            }
            val anchor = registry.entryAt(down.position.x, down.position.y)
                ?: return@awaitEachGesture
            if (!awaitLongPress(down)) return@awaitEachGesture
            val logic = SelectionDragLogic(anchor, registry, haptics, flipSlop)
            var pointerY = down.position.y
            logic.start(pointerY)
            val ticker = launch {
                var lastNanos = System.nanoTime()
                while (isActive) {
                    delay(ScrollTickMs)
                    val now = System.nanoTime()
                    val seconds = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, MaxFrameSeconds)
                    lastNanos = now
                    logic.repaint(pointerY)
                    val band = registry.band() ?: continue
                    val delta = edgeScrollDelta(
                        pointerY = pointerY,
                        band = band,
                        bottomEdge = bottomEdge.px,
                        rampUp = rampUp,
                        rampDown = rampDown,
                        maxSpeed = maxSpeed,
                        seconds = seconds,
                    )
                    if (delta == 0f) continue
                    registry.scrollByDelta(delta)
                }
            }
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    change.consume()
                    pointerY = change.position.y
                    logic.drag(pointerY)
                }
            } finally {
                ticker.cancel()
                logic.stop()
            }
        }
    }
}

private suspend fun AwaitPointerEventScope.awaitLongPress(down: PointerInputChange): Boolean {
    var cancelled = false
    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (!cancelled) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                cancelled = true
            } else if ((change.position - down.position).getDistance() >
                viewConfiguration.touchSlop
            ) {
                cancelled = true
            }
        }
    }
    return !cancelled
}

internal fun edgeScrollDelta(
    pointerY: Float,
    band: SelectionBand,
    bottomEdge: Float?,
    rampUp: Float,
    rampDown: Float,
    maxSpeed: Float,
    seconds: Float,
): Float {
    val topTrigger = band.top.coerceAtLeast(rampUp)
    val bottomTrigger = bottomEdge ?: (band.bottom - rampDown)
    return when {
        pointerY > bottomTrigger ->
            ((pointerY - bottomTrigger) / rampDown).coerceIn(0f, 1f) * maxSpeed * seconds
        pointerY < topTrigger ->
            -((topTrigger - pointerY) / rampUp).coerceIn(0f, 1f) * maxSpeed * seconds
        else -> 0f
    }
}

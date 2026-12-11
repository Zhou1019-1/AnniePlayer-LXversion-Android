package com.annieplayer.annie_music.kt.widgets

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import com.annieplayer.annie_music.kt.ui.theme.AppColors
import com.annieplayer.annie_music.kt.ui.theme.AppIconSize
import com.annieplayer.annie_music.kt.ui.theme.AppSize
import com.annieplayer.annie_music.kt.ui.theme.AppSpacing
import kotlin.math.roundToInt

internal class TrackReorderState(
    private val rowHeightPx: Float,
    private val clampTop: () -> Float,
    private val clampBottom: () -> Float,
) {
    var from by mutableIntStateOf(-1)
        private set
    var target by mutableIntStateOf(-1)
        private set
    var offset by mutableFloatStateOf(0f)
        private set
    var settleIndex by mutableIntStateOf(-1)
        private set
    var settleOffset by mutableFloatStateOf(0f)
        private set
    var overlayTop by mutableFloatStateOf(0f)
        private set

    private var downY = 0f
    private var pointerY = 0f
    private var scrolled = 0f
    private var slotTop = 0f

    val dragging: Boolean get() = from >= 0

    fun start(index: Int, pointerY: Float, slotTopPx: Float) {
        from = index
        target = index
        offset = 0f
        downY = pointerY
        this.pointerY = pointerY
        scrolled = 0f
        slotTop = slotTopPx
        overlayTop = slotTopPx
    }

    fun moveTo(pointerY: Float) {
        if (!dragging) return
        this.pointerY = pointerY
        recompute()
    }

    fun addScroll(consumed: Float) {
        if (!dragging) return
        scrolled += consumed
        recompute()
    }

    fun finish(itemCount: Int): Pair<Int, Int>? {
        val from = from
        val to = target
        val applied = if (from >= 0 && to >= 0 && to != from && from < itemCount) {
            settleIndex = to
            settleOffset = offset - (to - from) * rowHeightPx
            from to to
        } else {
            null
        }
        this.from = -1
        target = -1
        offset = 0f
        scrolled = 0f
        return applied
    }

    fun shiftFor(index: Int): Float {
        if (!dragging || index == from) return 0f
        return when {
            target > from && index in (from + 1)..target -> -rowHeightPx
            target < from && index in target until from -> rowHeightPx
            else -> 0f
        }
    }

    fun overlayIndex(): Int = if (dragging) from else -1

    fun clearSettle() {
        settleOffset = 0f
        settleIndex = -1
    }

    private fun recompute() {
        if (rowHeightPx <= 0f) return
        val currentSlotTop = slotTop - scrolled
        var next = (pointerY - downY) + scrolled
        val minOffset = clampTop() - currentSlotTop
        val maxOffset = clampBottom() - rowHeightPx - currentSlotTop
        if (maxOffset >= minOffset) next = next.coerceIn(minOffset, maxOffset)
        offset = next
        overlayTop = currentSlotTop + next
        target = from + (next / rowHeightPx).roundToInt()
    }
}

@Composable
internal fun TrackReorderState.bindTo(itemCount: Int, onCommit: (Int, Int) -> Unit): ReorderBridge {
    val registry = LocalSelectionDragRegistry.current
    val bridge = remember { ReorderBridge() }
    bridge.onStart = { index, pointerY ->
        if (index in 0 until itemCount) {
            val slotTop = registry?.entryAt(pointerY)?.bounds?.top ?: 0f
            start(index, pointerY, slotTop)
        }
    }
    bridge.onMove = { pointerY -> moveTo(pointerY) }
    bridge.onScroll = { consumed -> addScroll(consumed) }
    bridge.onEnd = {
        finish(itemCount)?.let { (from, to) -> onCommit(from, to) }
    }
    SideEffect { registry?.reorder = bridge }
    DisposableEffect(registry, bridge) {
        onDispose { if (registry?.reorder === bridge) registry.reorder = null }
    }
    return bridge
}

@Composable
internal fun TrackReorderSettleWatcher(state: TrackReorderState) {
    val index = state.settleIndex
    LaunchedEffect(index) {
        if (index < 0) return@LaunchedEffect
        withFrameNanos { }
        state.clearSettle()
    }
}

@Composable
internal fun TrackReorderShift(state: TrackReorderState, index: Int): Float {
    val settleTarget = if (index == state.settleIndex) state.settleOffset else 0f
    val settle by animateFloatAsState(
        targetValue = settleTarget,
        animationSpec = spring(
            stiffness = Spring.StiffnessMediumLow,
            dampingRatio = Spring.DampingRatioNoBouncy,
        ),
        label = "trackReorderSettle",
    )
    return state.shiftFor(index) + settle
}

@Composable
internal fun TrackReorderHandle(index: Int, dragging: Boolean) {
    val registry = LocalSelectionDragRegistry.current
    val owner = remember { Any() }
    DisposableEffect(registry, owner) {
        onDispose { registry?.detachSlot(owner) }
    }
    Box(
        modifier = Modifier
            .size(width = AppSpacing.sp24, height = AppSize.detailRowHeight - AppSpacing.sp20)
            .onGloballyPositioned { registry?.attachSlot(owner, index, it.boundsInRoot()) }
            .semantics { contentDescription = "按住拖动排序" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Menu,
            contentDescription = null,
            tint = if (dragging) AppColors.white else AppColors.whiteA40,
            modifier = Modifier.size(AppIconSize.icon18),
        )
    }
}

@Composable
internal fun TrackReorderOverlay(
    state: TrackReorderState,
    itemCount: Int,
    content: @Composable (index: Int) -> Unit,
) {
    val index = state.overlayIndex()
    if (index < 0 || index >= itemCount) return
    val top = state.overlayTop
    CompositionLocalProvider(LocalSelectionDragRegistry provides null) {
        Box(
            modifier = Modifier
                .zIndex(3f)
                .offset { IntOffset(0, top.roundToInt()) },
        ) {
            content(index)
        }
    }
}

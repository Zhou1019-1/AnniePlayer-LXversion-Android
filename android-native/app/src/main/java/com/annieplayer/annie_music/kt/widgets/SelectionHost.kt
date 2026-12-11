package com.annieplayer.annie_music.kt.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.Color
import com.annieplayer.annie_music.kt.ui.theme.AppColors
import com.annieplayer.annie_music.kt.ui.theme.ColorPalette

@Stable
class SelectionHostState {
    var active by mutableStateOf(false)
        private set

    val ids: SnapshotStateList<String> = mutableStateListOf()

    fun enter() {
        active = true
    }

    fun exit() {
        active = false
        ids.clear()
    }

    fun toggle(id: String) {
        if (!ids.remove(id)) ids.add(id)
    }

    fun contains(id: String): Boolean = ids.contains(id)

    fun selectedAll(allIds: List<String>): Boolean =
        allIds.isNotEmpty() && ids.size == allIds.size

    fun toggleAll(allIds: List<String>) {
        val all = selectedAll(allIds)
        ids.clear()
        if (!all) ids.addAll(allIds)
    }
}

@Composable
fun rememberSelectionHost(
    isTop: Boolean,
    onExit: () -> Unit = {},
): SelectionHostState {
    val state = remember { SelectionHostState() }
    BackHandler(enabled = isTop && state.active) {
        state.exit()
        onExit()
    }
    return state
}

@Composable
fun SelectionHostActions(
    state: SelectionHostState,
    allIds: List<String>,
    palette: ColorPalette? = null,
    accent: Color = AppColors.white,
    leading: (@Composable () -> Unit)? = null,
) {
    SelectModeActions(
        selectMode = state.active,
        selectedAll = state.selectedAll(allIds),
        onToggleSelectAll = { state.toggleAll(allIds) },
        onToggleSelectMode = {
            if (state.active) state.exit() else state.enter()
        },
        accent = accent,
        palette = palette,
        leading = leading,
    )
}

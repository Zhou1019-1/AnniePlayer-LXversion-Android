package com.annieplayer.annie_music.kt.widgets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics

private val pageSheetLayerCount = mutableIntStateOf(0)

val pageSheetLayerVisible: Boolean
    get() = pageSheetLayerCount.intValue > 0

@Composable
fun SheetLayerRegistration(visible: Boolean) {
    DisposableEffect(visible) {
        if (visible) pageSheetLayerCount.intValue++
        onDispose { if (visible) pageSheetLayerCount.intValue-- }
    }
}

@Composable
fun Modifier.hideWhenPageSheetOpen(): Modifier =
    if (pageSheetLayerVisible) clearAndSetSemantics { } else this

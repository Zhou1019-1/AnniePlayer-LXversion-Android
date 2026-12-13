package com.annieplayer.annie_music.kt.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.annieplayer.annie_music.kt.core.routing.BackTarget

val LocalOverlayTopLayer = compositionLocalOf { BackTarget.NONE }

@Composable
fun ProvideOverlayTopLayer(top: BackTarget, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalOverlayTopLayer provides top, content = content)
}

@Composable
fun A11yTopLayer(target: BackTarget, content: @Composable () -> Unit) {
    val isTop = LocalOverlayTopLayer.current == target
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isTop) Modifier else Modifier.clearAndSetSemantics { }),
    ) {
        content()
    }
}

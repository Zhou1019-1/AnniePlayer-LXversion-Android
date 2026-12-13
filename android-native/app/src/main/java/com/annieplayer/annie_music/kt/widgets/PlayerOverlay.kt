package com.annieplayer.annie_music.kt.widgets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val PlayerSheetCorner = 18.dp

@Composable
fun PlayerOverlay(
    visible: Boolean,
    onClose: () -> Unit,
    progress: () -> Float,
    modifier: Modifier = Modifier,
    slideFrom: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    OverlayShell(visible = visible, title = "播放页", onBack = onClose)

    val density = LocalDensity.current
    val fromPx = with(density) { slideFrom.toPx() }
    val cornerPx = with(density) { PlayerSheetCorner.toPx() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val slide = playerHeroSlide(progress())
                val openTravel = if (fromPx > 0f) fromPx else size.height
                translationY = (1f - slide) * if (visible) openTravel else size.height
                val corner = cornerPx * (1f - slide)
                shape = RoundedCornerShape(topStart = corner.toDp(), topEnd = corner.toDp())
                clip = true
                alpha = if (visible) (slide / 0.18f).coerceIn(0f, 1f) else 1f
            },
    ) {
        if (visible) Box(modifier = Modifier.fillMaxSize().blockTouches())
        content()
    }
}

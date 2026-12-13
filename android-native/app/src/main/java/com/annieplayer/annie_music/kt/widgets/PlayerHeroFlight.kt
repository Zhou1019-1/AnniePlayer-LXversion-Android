package com.annieplayer.annie_music.kt.widgets

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.annieplayer.annie_music.kt.ui.theme.AdaptiveLayout
import com.annieplayer.annie_music.kt.ui.theme.AppRadius
import com.annieplayer.annie_music.kt.ui.theme.AppSize
import com.annieplayer.annie_music.kt.ui.theme.AppSpacing

data class PlayerHeroSlot(
    val centerX: Float,
    val centerY: Float,
    val size: Float,
)

internal const val PlayerHeroOpenMs = 260
internal const val PlayerHeroCloseMs = 200
internal const val PlayerHeroSettleStart = 0.94f

internal val PlayerHeroEase: Easing = FastOutSlowInEasing

internal fun playerHeroSettle(raw: Float): Float =
    ((raw - PlayerHeroSettleStart) / (1f - PlayerHeroSettleStart)).coerceIn(0f, 1f)

internal fun playerHeroBarAlpha(raw: Float): Float = if (raw > 0.002f) 0f else 1f

internal fun playerHeroSlide(raw: Float): Float =
    PlayerHeroEase.transform(raw.coerceIn(0f, 1f))

@Composable
internal fun PlayerHeroFlightHost(
    progress: () -> Float,
    miniState: Boolean,
    bottomInset: Dp,
    dst: PlayerHeroSlot?,
    cover: String,
) {
    if (dst == null || dst.size <= 0f) return
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val barCover = AppSize.bottomBarCoverSize
        val coverPx = with(density) { barCover.toPx() }
        val insetPx = with(density) { bottomInset.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val srcCenterX = if (miniState) {
            widthPx * 0.08f + with(density) { (AppSpacing.sp10 + barCover / 2).toPx() }
        } else {
            widthPx / 2f
        }
        val src = PlayerHeroSlot(
            centerX = srcCenterX,
            centerY = heightPx - insetPx - coverPx / 2f,
            size = coverPx,
        )
        PlayerHeroFlight(progress = progress, src = src, dst = dst, cover = cover)
    }
}

@Composable
private fun PlayerHeroFlight(
    progress: () -> Float,
    src: PlayerHeroSlot,
    dst: PlayerHeroSlot,
    cover: String,
) {
    val density = LocalDensity.current
    val half = dst.size / 2f
    val left = with(density) { (dst.centerX - half).toDp() }
    val top = with(density) { (dst.centerY - half).toDp() }
    val side = with(density) { dst.size.toDp() }

    AsyncImage(
        model = cover,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .offset(x = left, y = top)
            .size(side)
            .graphicsLayer {
                val raw = progress()
                val pos = playerHeroSlide(raw)
                val centerX = src.centerX + (dst.centerX - src.centerX) * pos
                val centerY = src.centerY + (dst.centerY - src.centerY) * pos
                translationX = centerX - dst.centerX
                translationY = centerY - dst.centerY
                val scale = (src.size + (dst.size - src.size) * pos) / dst.size
                scaleX = scale
                scaleY = scale
                shape = RoundedCornerShape(AppRadius.r16)
                clip = true
                alpha = when {
                    raw <= 0.002f -> 0f
                    else -> 1f - playerHeroSettle(raw)
                }
            },
    )
}

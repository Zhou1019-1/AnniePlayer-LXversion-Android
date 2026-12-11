package com.annieplayer.annie_music.kt.features.player

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val PlayerLandscapeMinWidth = 600.dp
internal val PlayerLandscapeControlsHoldMs = 10000L
internal val PlayerLandscapeSwipeThreshold = 28.dp
internal val PlayerLandscapeCoverMax = 420.dp
internal val PlayerLandscapeCompactHeight = 250.dp
internal val PlayerLandscapeStartPadding = 56.dp
internal val PlayerLandscapeEndPadding = 32.dp

internal data class PlayerLandscapeGeometry(
    val coverSize: Dp,
    val gap: Dp,
    val compact: Boolean,
)

internal fun playerLandscapeGeometry(availableWidth: Dp, availableHeight: Dp): PlayerLandscapeGeometry {
    val compact = availableHeight < PlayerLandscapeCompactHeight
    val gap = if (compact) 12.dp else 20.dp
    val cover = minOf(
        availableHeight,
        availableWidth * 0.44f,
        PlayerLandscapeCoverMax,
    ).coerceAtLeast(96.dp)
    return PlayerLandscapeGeometry(
        coverSize = cover,
        gap = gap,
        compact = compact,
    )
}

package com.annieplayer.annie_music.kt.features.player

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal data class PlayerLyricInsets(
    val topInset: Dp,
    val activeInset: Dp,
    val topGap: Dp,
) {
    val activeOffsetFromTop: Dp get() = topGap + activeInset
}

internal fun playerLyricInsets(viewport: Dp, keepTopGap: Boolean): PlayerLyricInsets {
    val gap = if (keepTopGap) TopGap else 0.dp
    return PlayerLyricInsets(
        topInset = viewport * TopInsetFraction,
        activeInset = (ActiveInset - gap).coerceAtLeast(0.dp),
        topGap = gap,
    )
}

private const val TopInsetFraction = 0.375f

private val ActiveInset = 16.dp

private val TopGap = 12.dp

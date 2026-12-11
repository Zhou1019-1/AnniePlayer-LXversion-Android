package com.annieplayer.annie_music.kt.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object AdaptiveLayout {

    fun bottomBarWidth(screenWidth: Dp): Dp {
        val byFraction = screenWidth * AppSize.bottomBarWidthFraction
        return if (byFraction > AppSize.bottomBarMaxWidth) AppSize.bottomBarMaxWidth else byFraction
    }

    fun sheetWidth(screenWidth: Dp): Dp = screenWidth

    fun drawerWidth(screenWidth: Dp): Dp = screenWidth * AppSize.drawerWidthFraction

    fun barHeight(screenWidth: Dp): Dp = AppSize.bottomBarHeight

    fun sheetBottomInset(screenWidth: Dp): Dp = AppSize.bottomBarHeight + AppSpacing.sp8

    fun listBottomInset(screenWidth: Dp): Dp = AppSize.bottomBarHeight * 2f

    fun bottomBarInset(screenWidth: Dp): Dp = listBottomInset(screenWidth)

    fun miniPlayerReserve(screenWidth: Dp): Dp = AppSize.miniPlayerReserve

    @Composable
    fun logicalWidth(): Dp = logicalSize().width

    @Composable
    fun barHeight(): Dp = barHeight(logicalWidth())

    @Composable
    fun sheetBottomInset(): Dp = sheetBottomInset(logicalWidth())

    @Composable
    fun listBottomInset(): Dp = listBottomInset(logicalWidth())

    @Composable
    fun bottomBarInset(): Dp = bottomBarInset(logicalWidth())

    @Composable
    fun miniPlayerReserve(): Dp = miniPlayerReserve(logicalWidth())
}

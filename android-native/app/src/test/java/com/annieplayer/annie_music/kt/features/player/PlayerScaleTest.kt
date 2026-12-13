package com.annieplayer.annie_music.kt.features.player

import androidx.compose.ui.unit.dp
import com.annieplayer.annie_music.kt.ui.theme.proportionalScaleFor
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerScaleTest {

    @Test
    fun `手机基准尺寸不缩放`() {
        assertEquals(1f, proportionalScaleFor(363.dp, 800.dp), 0.001f)
    }

    @Test
    fun `比基准更小的窗口也不缩小`() {
        assertEquals(1f, proportionalScaleFor(360.dp, 780.dp), 0.001f)
        assertEquals(1f, proportionalScaleFor(320.dp, 700.dp), 0.001f)
    }

    @Test
    fun `平板竖屏按高度取比例`() {
        assertEquals(1.6f, proportionalScaleFor(800.dp, 1280.dp), 0.001f)
        assertEquals(2.4f, proportionalScaleFor(1200.dp, 1920.dp), 0.001f)
    }

    @Test
    fun `折叠屏展开按较紧的一边取比例`() {
        assertEquals(1.8538f, proportionalScaleFor(674.dp, 1483.dp), 0.001f)
    }

    @Test
    fun `手机横屏不缩放`() {
        assertEquals(1f, proportionalScaleFor(800.dp, 363.dp), 0.001f)
    }

    @Test
    fun `平板横屏按横屏基准放大`() {
        assertEquals(1.6f, proportionalScaleFor(1280.dp, 800.dp), 0.001f)
        assertEquals(1.8538f, proportionalScaleFor(1483.dp, 674.dp), 0.001f)
        assertEquals(2.4f, proportionalScaleFor(1920.dp, 1200.dp), 0.001f)
    }

    @Test
    fun `比例封顶三倍`() {
        assertEquals(3f, proportionalScaleFor(4000.dp, 9000.dp), 0.001f)
    }

    @Test
    fun `零尺寸不炸`() {
        assertEquals(1f, proportionalScaleFor(0.dp, 0.dp), 0.001f)
    }
}

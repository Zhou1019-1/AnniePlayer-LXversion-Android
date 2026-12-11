package com.annieplayer.annie_music.kt.ui.theme

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class AdaptiveLayoutTest {

    private fun assertDp(expected: Float, actual: androidx.compose.ui.unit.Dp) {
        assertEquals(expected, actual.value, 0.01f)
    }

    @Test
    fun `基准尺寸维持原比例`() {
        assertDp(304.92f, AdaptiveLayout.bottomBarWidth(363.dp))
        assertDp(363f, AdaptiveLayout.sheetWidth(363.dp))
        assertDp(261.36f, AdaptiveLayout.drawerWidth(363.dp))
    }

    @Test
    fun `大屏不再截断内容宽度`() {
        assertDp(305f, AdaptiveLayout.bottomBarWidth(800.dp))
        assertDp(800f, AdaptiveLayout.sheetWidth(800.dp))
        assertDp(576f, AdaptiveLayout.drawerWidth(800.dp))
    }

    @Test
    fun `预留值恒为基准尺寸`() {
        assertDp(60f, AdaptiveLayout.barHeight(800.dp))
        assertDp(68f, AdaptiveLayout.sheetBottomInset(800.dp))
        assertDp(120f, AdaptiveLayout.listBottomInset(800.dp))
        assertDp(120f, AdaptiveLayout.bottomBarInset(800.dp))
        assertDp(92f, AdaptiveLayout.miniPlayerReserve(800.dp))
    }
}

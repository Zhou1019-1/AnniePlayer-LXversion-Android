package com.annieplayer.annie_music.kt.features.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PlayerLyricInsetsTest {

    @Test
    fun `active line offset is independent of the viewport height`() {
        for (viewport in listOf(60, 120, 200, 384, 500, 800, 1200)) {
            assertEquals(
                "viewport=$viewport",
                16f,
                playerLyricInsets(viewport.dp, keepTopGap = true).activeOffsetFromTop.value,
                0.01f,
            )
        }
    }

    @Test
    fun `top inset follows the viewport rather than the window`() {
        assertEquals(144f, playerLyricInsets(384.dp, keepTopGap = true).topInset.value, 0.01f)
        assertEquals(72f, playerLyricInsets(192.dp, keepTopGap = true).topInset.value, 0.01f)
        assertEquals(9f, playerLyricInsets(24.dp, keepTopGap = true).topInset.value, 0.01f)
    }

    @Test
    fun `top gap is carved out of the active inset`() {
        val insets = playerLyricInsets(384.dp, keepTopGap = true)
        assertEquals(12f, insets.topGap.value, 0.01f)
        assertEquals(4f, insets.activeInset.value, 0.01f)
    }

    @Test
    fun `landscape drops the top gap without moving the active line`() {
        val portrait = playerLyricInsets(384.dp, keepTopGap = true)
        val landscape = playerLyricInsets(384.dp, keepTopGap = false)
        assertEquals(0f, landscape.topGap.value, 0.01f)
        assertEquals(16f, landscape.activeInset.value, 0.01f)
        assertEquals(16f, portrait.activeOffsetFromTop.value, 0.01f)
        assertEquals(16f, landscape.activeOffsetFromTop.value, 0.01f)
        assertEquals(portrait.topInset.value, landscape.topInset.value, 0.01f)
    }

    @Test
    fun `insets never go negative on a degenerate viewport`() {
        val tiny = playerLyricInsets(0.dp, keepTopGap = true)
        assertEquals(0f, tiny.topInset.value, 0.01f)
        assertEquals(4f, tiny.activeInset.value, 0.01f)
        for (viewport in listOf(0, 1, 24, 384, 1200)) {
            for (keep in listOf(true, false)) {
                val insets = playerLyricInsets(viewport.dp, keepTopGap = keep)
                assertTrue("viewport=$viewport keep=$keep", insets.activeInset.value >= 0f)
                assertTrue("viewport=$viewport keep=$keep", insets.topInset.value >= 0f)
            }
        }
    }

    @Test
    fun `lyrics viewport is the container height not the window height`() {
        val source = playerScreenFile().readText()
        assertTrue(
            "PlayerScreen.kt 把整屏高度当歌词视口了",
            !source.contains("viewportHeight = screenH"),
        )
        assertTrue("竖屏歌词视口必须是分页区高度", source.contains("viewportHeight = pagerHeight"))
        assertTrue("横屏歌词视口必须是真实约束高度", source.contains("viewportHeight = maxHeight"))
        assertTrue("横屏必须关掉顶部空带", source.contains("keepTopGap = false"))
    }

    private fun playerScreenFile(): File {
        val relative = "src/main/java/com/annieplayer/annie_music/kt/features/player/PlayerScreen.kt"
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            for (candidate in listOf(dir, File(dir, "app"))) {
                val file = File(candidate, relative)
                if (file.isFile) return file
            }
            dir = dir.parentFile
        }
        error("找不到 $relative（cwd=${File("").absolutePath}）")
    }
}

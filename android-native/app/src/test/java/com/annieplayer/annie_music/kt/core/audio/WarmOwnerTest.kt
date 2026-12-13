package com.annieplayer.annie_music.kt.core.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WarmOwnerTest {

    private val url = "https://cdn.example.com/a.flac?token=1"

    @Test
    fun `代际号与目标都一致才继续`() {
        assertTrue(warmStillWanted(3, 3, url, url))
    }

    @Test
    fun `代际号变了立刻退出`() {
        assertFalse(warmStillWanted(3, 4, url, url))
    }

    @Test
    fun `目标 URL 换了立刻退出（漏取消也兜得住）`() {
        assertFalse(warmStillWanted(3, 3, url, "https://cdn.example.com/b.flac"))
    }

    @Test
    fun `目标被清空立刻退出`() {
        assertFalse(warmStillWanted(3, 3, url, null))
    }
}

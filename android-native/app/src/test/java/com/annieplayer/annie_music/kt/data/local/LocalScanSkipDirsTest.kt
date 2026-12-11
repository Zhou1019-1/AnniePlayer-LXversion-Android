package com.annieplayer.annie_music.kt.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalScanSkipDirsTest {

    @Test
    fun `聊天与网盘目录不参与跳过`() {
        for (name in listOf("Telegram", "WeChat", "tencent", "MicroMsg", "com.tencent.mm", "data")) {
            assertFalse("$name 不应在 SKIP_DIRS 里", name in LocalMediaScanner.SKIP_DIRS)
        }
    }

    @Test
    fun `照片视频与缓存目录仍然跳过`() {
        for (name in listOf("Android", "DCIM", "Pictures", "Movies", "cache", "Cache", "obb", ".thumbnails", "node_modules")) {
            assertTrue("$name 应仍在 SKIP_DIRS 里", name in LocalMediaScanner.SKIP_DIRS)
        }
    }

    @Test
    fun `DSD 扩展名在可扫描集合里`() {
        assertTrue("dsf" in AudioFileExtensions)
        assertTrue("dff" in AudioFileExtensions)
        assertTrue(isAudioFileName("12. SORCERER\u2019S APPRENTICE.DSF"))
    }
}

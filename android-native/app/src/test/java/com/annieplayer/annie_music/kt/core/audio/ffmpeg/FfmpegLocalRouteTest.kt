package com.annieplayer.annie_music.kt.core.audio.ffmpeg

import org.junit.Assert.assertEquals
import org.junit.Test

class FfmpegLocalRouteTest {

    private val path = "/storage/emulated/0/Music/a.flac"

    private fun decide(
        url: String = "file:///storage/emulated/0/Music/a.flac",
        nativeAvailable: Boolean = true,
        readable: Boolean = true,
        bitDepth: Int = 16,
        resolved: String = path,
    ): String = fullChainPathFor(
        url = url,
        nativeAvailable = nativeAvailable,
        resolvePath = { resolved },
        isReadable = { readable },
        bitDepthOf = { bitDepth },
    )

    @Test
    fun `普通本地文件一律走全链路`() {
        assertEquals(path, decide(bitDepth = 16))
        assertEquals(path, decide(bitDepth = 24))
        assertEquals(path, decide(bitDepth = 0))
    }

    @Test
    fun `超过 24bit 不拿统一换降级`() {
        assertEquals("", decide(bitDepth = 32))
    }

    @Test
    fun `没有真实路径的不走`() {
        assertEquals("", decide(url = "content://media/external/audio/media/42", resolved = ""))
        assertEquals("", decide(url = "https://x/a.flac"))
        assertEquals("", decide(url = ""))
    }

    @Test
    fun `native 不可用或文件读不到时不走`() {
        assertEquals("", decide(nativeAvailable = false))
        assertEquals("", decide(readable = false))
    }

    @Test
    fun `file 协议大小写不敏感`() {
        assertEquals(path, decide(url = "FILE:///storage/emulated/0/Music/a.flac"))
    }
}

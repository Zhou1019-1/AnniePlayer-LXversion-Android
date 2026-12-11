package com.annieplayer.annie_music.kt.data.source

import com.annieplayer.annie_music.kt.core.audio.umcrypto.UmCryptoKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LxMediaUrlParserTest {

    private val cdn =
        "http://aqqmusic.tc.qq.com/F0M0003Qui1q2u1Zho.mflac?guid=abc&vkey=DEADBEEF&uin=1&redirect=1"

    @Test
    fun `没有 fragment 时原样返回`() {
        val parsed = LxMediaUrlParser.parse(cdn)
        assertEquals(cdn, parsed.url)
        assertNull(parsed.ekey)
        assertTrue(!parsed.encrypted)
    }

    @Test
    fun `fragment 里的 ekey 被拆出来且不留在播放地址里`() {
        val parsed = LxMediaUrlParser.parse("$cdn#ekey=TDZEZ3JJYzVl")
        assertEquals(cdn, parsed.url)
        assertEquals("TDZEZ3JJYzVl", parsed.ekey)
        assertTrue(parsed.encrypted)
    }

    @Test
    fun `ekey 里的特殊字符要按 encodeURIComponent 还原`() {
        val parsed = LxMediaUrlParser.parse("$cdn#ekey=a%2Bb%2Fc%3D")
        assertEquals("a+b/c=", parsed.ekey)
    }

    @Test
    fun `fragment 里没有 ekey 时整串不动`() {
        val withTime = "$cdn#t=125"
        val parsed = LxMediaUrlParser.parse(withTime)
        assertEquals(withTime, parsed.url)
        assertNull(parsed.ekey)
    }

    @Test
    fun `空 fragment 只剥井号`() {
        val parsed = LxMediaUrlParser.parse("$cdn#")
        assertEquals(cdn, parsed.url)
        assertNull(parsed.ekey)
    }

    @Test
    fun `ekey 与其它参数同时出现也认得`() {
        val parsed = LxMediaUrlParser.parse("$cdn#t=9&ekey=XYZ&x=2")
        assertEquals(cdn, parsed.url)
        assertEquals("XYZ", parsed.ekey)
    }

    @Test
    fun `空白被裁掉`() {
        val parsed = LxMediaUrlParser.parse("  $cdn  ")
        assertEquals(cdn, parsed.url)
    }

    @Test
    fun `ekey 注册表按 url 取且不会秒过期`() {
        UmCryptoKeys.clear()
        UmCryptoKeys.put(cdn, "KEY1")
        assertEquals("KEY1", UmCryptoKeys.get(cdn))
        assertEquals("KEY1", UmCryptoKeys.get("$cdn#ekey=OTHER"))
        UmCryptoKeys.put(cdn, "KEY2", ttlMs = 1)
        assertEquals("KEY2", UmCryptoKeys.get(cdn))
        UmCryptoKeys.clear()
        assertNull(UmCryptoKeys.get(cdn))
    }

    @Test
    fun `注册表有上限不会无限长`() {
        UmCryptoKeys.clear()
        repeat(64) { UmCryptoKeys.put("https://example.com/$it.mflac", "k$it") }
        assertTrue(UmCryptoKeys.size() <= 32)
        assertEquals("k63", UmCryptoKeys.get("https://example.com/63.mflac"))
    }
}

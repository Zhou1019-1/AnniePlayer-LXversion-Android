package com.annieplayer.annie_music.kt.core.audio.umcrypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UmCryptoProbeTest {

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    private fun ascii(text: String): ByteArray = text.toByteArray(Charsets.US_ASCII)

    @Test
    fun `明文容器一律认得出`() {
        assertTrue(UmCryptoProbe.looksPlain(ascii("fLaC") + bytes(0, 0, 0, 34)))
        assertTrue(UmCryptoProbe.looksPlain(ascii("ID3") + bytes(3, 0, 0, 0)))
        assertTrue(UmCryptoProbe.looksPlain(bytes(0, 0, 0, 32) + ascii("ftypM4A ")))
        assertTrue(UmCryptoProbe.looksPlain(bytes(0xFF, 0xFB, 0x90, 0x64)))
        assertTrue(UmCryptoProbe.looksPlain(ascii("OggS") + bytes(0, 2)))
        assertTrue(UmCryptoProbe.looksPlain(ascii("RIFF") + bytes(0, 0, 0, 0)))
    }

    @Test
    fun `QMC 密文没有任何魔数`() {
        val cipherHead = bytes(0x31, 0x1B, 0x36, 0x71, 0x7A, 0x37, 0x6A, 0x12)
        assertFalse(UmCryptoProbe.looksPlain(cipherHead))
    }

    @Test
    fun `扩展名跟着明文魔数走而不是跟着请求档位`() {
        assertEquals(".flac", UmCryptoProbe.plainExtensionOf(ascii("fLaC") + bytes(0, 0, 0, 34)))
        assertEquals(".mp3", UmCryptoProbe.plainExtensionOf(bytes(0xFF, 0xFB, 0x90, 0x64)))
        assertNull(UmCryptoProbe.plainExtensionOf(bytes(0x31, 0x1B, 0x36, 0x71)))
    }

    @Test
    fun `无 ekey 的探测结果需要外部密钥`() {
        val json = """{"format":"qmc2","footerSize":0,"plainLen":55397039,"ekey":null,"suspected":true}"""
        val descriptor = UmCryptoProbe.parse(json, 55397039L)
        assertNotNull(descriptor)
        assertEquals("qmc2", descriptor!!.formatId)
        assertEquals(55397039L, descriptor.plainLen)
        assertNull(descriptor.embeddedEkey)
        assertFalse(descriptor.hasEmbeddedKey)
        assertEquals(UmCryptoFormat.Qmc, descriptor.format)
    }

    @Test
    fun `内嵌 ekey 的探测结果可以自解`() {
        val json = """{"format":"qmc2","footerSize":283,"plainLen":1000,"ekey":"ABC+/="}"""
        val descriptor = UmCryptoProbe.parse(json, 1283L)!!
        assertEquals(283L, descriptor.footerSize)
        assertEquals(1000L, descriptor.plainLen)
        assertTrue(descriptor.hasEmbeddedKey)
        assertEquals("ABC+/=", descriptor.embeddedEkey)
    }

    @Test
    fun `明文响应不算加密`() {
        assertNull(UmCryptoProbe.parse("""{"encrypted":false}""", 4096L))
        assertNull(UmCryptoProbe.parse("", 4096L))
        assertNull(UmCryptoProbe.parse("not json", 4096L))
    }

    @Test
    fun `缺 plainLen 时按总长减页脚推出来`() {
        val json = """{"format":"qmc2","footerSize":704}"""
        val descriptor = UmCryptoProbe.parse(json, 10_000L)!!
        assertEquals(9_296L, descriptor.plainLen)
    }

    @Test
    fun `格式能力表可解析`() {
        assertEquals(listOf("qmc2"), UmCryptoProbe.formatIdsOf("""{"formats":["qmc2"],"version":"0.1.0"}"""))
        assertTrue(UmCryptoProbe.formatIdsOf("garbage").isEmpty())
    }
}

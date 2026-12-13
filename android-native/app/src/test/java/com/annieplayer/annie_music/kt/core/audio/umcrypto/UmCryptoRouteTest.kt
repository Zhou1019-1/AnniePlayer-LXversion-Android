package com.annieplayer.annie_music.kt.core.audio.umcrypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UmCryptoRouteTest {

    private fun ascii(text: String): ByteArray = text.toByteArray(Charsets.US_ASCII)

    private val flacHead = ascii("fLaC") + ByteArray(28)
    private val cipherHead = ByteArray(32) { (it * 7 + 3).toByte() }

    @Test
    fun `明文首包不再探测`() {
        assertFalse(UmCryptoRoute.sniffRequired("https://x/a.flac?token=1", flacHead, false))
        assertFalse(UmCryptoRoute.sniffRequired("https://x/a.mp3", ascii("ID3") + ByteArray(29), false))
        assertFalse(UmCryptoRoute.sniffRequired("https://x/a.m4a", ascii("\u0000\u0000\u0000 ftypM4A ") + ByteArray(20), false))
    }

    @Test
    fun `密文首包必须探测`() {
        assertTrue(UmCryptoRoute.sniffRequired("https://x/a.flac", cipherHead, false))
        assertTrue(UmCryptoRoute.sniffRequired("https://x/a.bin", cipherHead, false))
    }

    @Test
    fun `带了 ekey 一律探测`() {
        assertTrue(UmCryptoRoute.sniffRequired("https://x/a.flac", flacHead, true))
    }

    @Test
    fun `加密后缀不信任首包`() {
        assertTrue(UmCryptoRoute.sniffRequired("https://x/a.mflac", flacHead, false))
        assertTrue(UmCryptoRoute.sniffRequired("https://x/a.MGG", flacHead, false))
        assertTrue(UmCryptoRoute.sniffRequired("https://x/a.qmcflac", flacHead, false))
    }

    @Test
    fun `首包为空必须探测`() {
        assertTrue(UmCryptoRoute.sniffRequired("https://x/a.flac", ByteArray(0), false))
    }

    @Test
    fun `后缀从带参数与 fragment 的地址里取对`() {
        assertEquals("mflac", UmCryptoRoute.extensionOf("https://x/y.mflac?vkey=1#ekey=abc"))
        assertEquals("flac", UmCryptoRoute.extensionOf("https://x/y.FLAC"))
        assertEquals("", UmCryptoRoute.extensionOf("https://x/stream"))
    }
}

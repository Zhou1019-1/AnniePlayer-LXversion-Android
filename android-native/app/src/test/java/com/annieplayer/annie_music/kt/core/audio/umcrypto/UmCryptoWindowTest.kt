package com.annieplayer.annie_music.kt.core.audio.umcrypto

import org.junit.Assert.assertEquals
import org.junit.Test

class UmCryptoWindowTest {

    @Test
    fun `从头打开返回总量`() {
        assertEquals(100L, UmCryptoWindow.open(0L, 100L, 100L, UmCryptoWindow.UNKNOWN))
    }

    @Test
    fun `跳进后半段剩余的仍是明文余量`() {
        assertEquals(10L, UmCryptoWindow.open(90L, 10L, 100L, UmCryptoWindow.UNKNOWN))
        assertEquals(30L, UmCryptoWindow.open(70L, 30L, 100L, UmCryptoWindow.UNKNOWN))
    }

    @Test
    fun `跳过头返回零`() {
        assertEquals(0L, UmCryptoWindow.open(120L, 0L, 100L, UmCryptoWindow.UNKNOWN))
    }

    @Test
    fun `明文总量未知时沿用上游余量`() {
        assertEquals(4096L, UmCryptoWindow.open(90L, 4096L, UmCryptoWindow.UNKNOWN, UmCryptoWindow.UNKNOWN))
        assertEquals(
            UmCryptoWindow.UNKNOWN,
            UmCryptoWindow.open(90L, UmCryptoWindow.UNKNOWN, UmCryptoWindow.UNKNOWN, UmCryptoWindow.UNKNOWN),
        )
    }

    @Test
    fun `请求长度小于余量时取请求长度`() {
        assertEquals(64L, UmCryptoWindow.open(0L, 100L, 100L, 64L))
        assertEquals(10L, UmCryptoWindow.open(90L, 10L, 100L, 64L))
    }

    @Test
    fun `读取后余量递减且不下溢`() {
        assertEquals(100L, UmCryptoWindow.advance(200L, 100))
        assertEquals(0L, UmCryptoWindow.advance(50L, 64))
        assertEquals(UmCryptoWindow.UNKNOWN, UmCryptoWindow.advance(UmCryptoWindow.UNKNOWN, 64))
    }
}

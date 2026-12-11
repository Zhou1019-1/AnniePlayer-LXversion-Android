package com.annieplayer.annie_music.kt.core.audio.umcrypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UmCryptoFailureTest {

    private fun descriptor(ekey: String? = null) = UmCryptoDescriptor(
        formatId = "qmc2",
        footerSize = 0,
        plainLen = 1024,
        embeddedEkey = ekey,
        rawJson = "{}",
    )

    @Test
    fun `缺少解密组件时指向安装包而不是音源`() {
        val text = UmCryptoFailure.message(null, hasEkey = false, nativeAvailable = false)
        assertTrue(text, text.contains("缺少解密组件"))
        assertTrue(text, text.contains("libumcrypto.so"))
    }

    @Test
    fun `认不出格式时说清楚既不是明文也不是已知加密`() {
        val text = UmCryptoFailure.message(null, hasEkey = true, nativeAvailable = true)
        assertTrue(text, text.contains("既不是已知的明文音频"))
    }

    @Test
    fun `没有 ekey 时点明插件该做什么`() {
        val text = UmCryptoFailure.message(descriptor(), hasEkey = false, nativeAvailable = true)
        assertTrue(text, text.contains("没有携带 ekey"))
        assertTrue(text, text.contains("#ekey="))
        assertTrue(text, text.contains("qmc2"))
    }

    @Test
    fun `文件自带 ekey 时不报缺 ekey`() {
        val text = UmCryptoFailure.message(descriptor("TDZEZ3"), hasEkey = false, nativeAvailable = true)
        assertTrue(text, text.contains("解密失败"))
        assertTrue(text, !text.contains("没有携带 ekey"))
    }

    @Test
    fun `底层原因原样带出来`() {
        val text = UmCryptoFailure.message(
            descriptor(),
            hasEkey = true,
            nativeAvailable = true,
            reason = "qmc ekey: EKey is too short for decryption",
        )
        assertEquals("加密音频解密失败（qmc2）：qmc ekey: EKey is too short for decryption", text)
    }

    @Test
    fun `没有底层原因时给默认解释`() {
        val text = UmCryptoFailure.message(descriptor(), hasEkey = true, nativeAvailable = true)
        assertTrue(text, text.contains("ekey 与文件不匹配"))
    }
}

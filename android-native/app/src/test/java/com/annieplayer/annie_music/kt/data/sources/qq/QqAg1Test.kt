package com.annieplayer.annie_music.kt.data.sources.qq

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class QqAg1Test {

    @Test
    fun zzc_sign_matches_rust_vectors() {
        assertEquals("zzcf8e26805gyafigxmxjehoe02mvsjjgtwzw6f1a05f9", QqAg1.zzcSign("{}".toByteArray()))
        assertEquals(
            "zzc2a75107lfom5vfrr1wruwzj7j0vmg6zif415897d25",
            QqAg1.zzcSign("""{"comm":{"ct":"11"}}""".toByteArray()),
        )
        assertEquals("zzc163db6e8l6noj1uu5ylcp8kabaw6rnxos4b998e04e", QqAg1.zzcSign("abc".toByteArray()))
        assertEquals("zzcced8026isvhrnzcvbk5anphu9nqfsgv9ga0ba66302", QqAg1.zzcSign("中文".toByteArray()))
    }

    @Test
    fun zzc_sign_is_stable_and_lowercase() {
        val a = QqAg1.zzcSign("""{"a":1}""".toByteArray())
        val b = QqAg1.zzcSign("""{"a":1}""".toByteArray())
        assertEquals(a, b)
        assertEquals(a.lowercase(), a)
    }

    @Test
    fun response_xor_is_involution() {
        val plain = """{"code":0,"req_0":{"code":0}}""".toByteArray()
        val masked = QqAg1.decrypt(plain)
        assertArrayEquals(plain, QqAg1.decrypt(masked))
        assertEquals(plain.size, masked.size)
    }

    @Test
    fun encrypt_outputs_ascii_base64() {
        val out = QqAg1.encrypt("""{"x":1}""".toByteArray())
        val text = String(out, Charsets.US_ASCII)
        assertEquals(true, text.all { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' })
        assertEquals(0, text.length % 4)
        assertEquals(12 + 7 + 16, (text.length / 4) * 3 - (text.count { it == '=' }))
    }

    @Test
    fun encrypt_is_randomised() {
        val plain = "same".toByteArray()
        val a = String(QqAg1.encrypt(plain), Charsets.US_ASCII)
        val b = String(QqAg1.encrypt(plain), Charsets.US_ASCII)
        assertEquals(false, a == b)
    }
}

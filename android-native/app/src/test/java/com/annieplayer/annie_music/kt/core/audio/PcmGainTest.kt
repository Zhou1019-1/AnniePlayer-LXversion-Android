package com.annieplayer.annie_music.kt.core.audio

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test

class PcmGainTest {

    private fun le16(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte())

    private fun read16(b: ByteArray, at: Int = 0): Int =
        ((b[at].toInt() and 0xFF) or (b[at + 1].toInt() shl 8)).toShort().toInt()

    private fun le24(v: Int): ByteArray =
        byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte())

    private fun read24(b: ByteArray): Int {
        var v = (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8) or
            ((b[2].toInt() and 0xFF) shl 16)
        if (v and 0x800000 != 0) v = v or -0x1000000
        return v
    }

    private fun le32(v: Int): ByteArray =
        byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())

    private fun read32(b: ByteArray): Int =
        (b[0].toInt() and 0xFF) or ((b[1].toInt() and 0xFF) shl 8) or
            ((b[2].toInt() and 0xFF) shl 16) or (b[3].toInt() shl 24)

    @Test
    fun `16 bit 半幅增益`() {
        val b = le16(16384) + le16(-16384)
        PcmGain.scale(b, 0, b.size, C.ENCODING_PCM_16BIT, 0.5f)
        assertEquals(8192, read16(b, 0))
        assertEquals(-8192, read16(b, 2))
    }

    @Test
    fun `24 bit 半幅增益保持符号`() {
        val b = le24(4_194_304) + le24(-4_194_304)
        PcmGain.scale(b, 0, b.size, C.ENCODING_PCM_24BIT, 0.5f)
        assertEquals(2_097_152, read24(b.copyOfRange(0, 3)))
        assertEquals(-2_097_152, read24(b.copyOfRange(3, 6)))
    }

    @Test
    fun `32 bit 整数半幅增益`() {
        val b = le32(1_073_741_824) + le32(-1_073_741_824)
        PcmGain.scale(b, 0, b.size, C.ENCODING_PCM_32BIT, 0.5f)
        assertEquals(536_870_912, read32(b.copyOfRange(0, 4)))
        assertEquals(-536_870_912, read32(b.copyOfRange(4, 8)))
    }

    @Test
    fun `float 半幅增益`() {
        val b = le32(0.5f.toRawBits()) + le32((-0.25f).toRawBits())
        PcmGain.scale(b, 0, b.size, C.ENCODING_PCM_FLOAT, 0.5f)
        assertEquals(0.25f, Float.fromBits(read32(b.copyOfRange(0, 4))), 1e-6f)
        assertEquals(-0.125f, Float.fromBits(read32(b.copyOfRange(4, 8))), 1e-6f)
    }

    @Test
    fun `增益为一字节不动`() {
        val b = le16(12345) + le16(-23456)
        val copy = b.copyOf()
        PcmGain.scale(b, 0, b.size, C.ENCODING_PCM_16BIT, 1f)
        assertEquals(copy.toList(), b.toList())
    }

    @Test
    fun `非 PCM 编码不缩放`() {
        val b = le16(1000)
        val copy = b.copyOf()
        PcmGain.scale(b, 0, b.size, C.ENCODING_INVALID, 0.5f)
        assertEquals(copy.toList(), b.toList())
        assertEquals(0, PcmGain.sampleBytes(C.ENCODING_INVALID))
    }
}

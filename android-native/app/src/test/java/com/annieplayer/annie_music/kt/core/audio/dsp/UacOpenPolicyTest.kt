package com.annieplayer.annie_music.kt.core.audio.dsp

import com.annieplayer.annie_music.kt.core.audio.dsd.UsbDacCaps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UacOpenPolicyTest {

    private fun play(caps: UsbDacCaps?, rate: Int, raw: Boolean = false): UacOpenDecision.Play {
        val d = UacOpenPolicy.decide(caps, UacOpenRequest(rate = rate, raw = raw))
        assertTrue("期望 Play，实际 $d", d is UacOpenDecision.Play)
        return d as UacOpenDecision.Play
    }

    @Test
    fun `没读到能力时照原样试`() {
        val d = play(null, 44100)
        assertEquals(44100, d.rate)
        assertEquals(false, d.resample)
    }

    @Test
    fun `UAC1 只声明 48000 时 44100 改成 48000 并重采样`() {
        val caps = UsbDacCaps(pcmRates = setOf(48000), uacVersion = 1)
        val d = play(caps, 44100)
        assertEquals(48000, d.rate)
        assertTrue(d.resample)
    }

    @Test
    fun `UAC1 请求率已在声明里就不重采样`() {
        val caps = UsbDacCaps(pcmRates = setOf(48000), uacVersion = 1)
        val d = play(caps, 48000)
        assertEquals(48000, d.rate)
        assertEquals(false, d.resample)
    }

    @Test
    fun `UAC2 有时钟源 不在声明里的率也照请求送`() {
        val caps = UsbDacCaps(pcmRates = setOf(48000), uacVersion = 2)
        val d = play(caps, 88200)
        assertEquals(88200, d.rate)
        assertEquals(false, d.resample)
    }

    @Test
    fun `UAC1 多档声明时取最接近的一档`() {
        val caps = UsbDacCaps(pcmRates = setOf(44100, 48000), uacVersion = 1)
        val d = play(caps, 96000)
        assertEquals(48000, d.rate)
        assertTrue(d.resample)
    }

    @Test
    fun `设备没声明率时按请求送`() {
        val caps = UsbDacCaps(pcmRates = null, uacVersion = 2)
        val d = play(caps, 176400)
        assertEquals(176400, d.rate)
        assertEquals(false, d.resample)
    }

    @Test
    fun `没有 raw 通道时拒绝 raw 请求`() {
        val caps = UsbDacCaps(pcmRates = setOf(48000), hasRawAlt = false, uacVersion = 2)
        val d = UacOpenPolicy.decide(caps, UacOpenRequest(rate = 88200, raw = true))
        assertTrue(d is UacOpenDecision.Refuse)
    }

    @Test
    fun `raw 通道声明的率不含请求率时拒绝`() {
        val caps = UsbDacCaps(
            pcmRates = setOf(48000),
            hasRawAlt = true,
            rawRates = setOf(88200),
            uacVersion = 2,
        )
        val d = UacOpenPolicy.decide(caps, UacOpenRequest(rate = 176400, raw = true))
        assertTrue(d is UacOpenDecision.Refuse)
    }

    @Test
    fun `raw 通道声明为空时按请求送`() {
        val caps = UsbDacCaps(
            pcmRates = setOf(48000),
            hasRawAlt = true,
            rawRates = emptySet(),
            uacVersion = 2,
        )
        val d = play(caps, 176400, raw = true)
        assertEquals(176400, d.rate)
    }
}

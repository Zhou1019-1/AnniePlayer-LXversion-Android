package com.annieplayer.annie_music.kt.core.audio.dsd

import com.annieplayer.annie_music.kt.core.audio.DsdLevel
import com.annieplayer.annie_music.kt.core.audio.SinkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DsdTransportPlanTest {

    private fun decide(
        wanted: DsdTransport,
        level: DsdLevel? = DsdLevel.dsd64,
        sink: SinkKind = SinkKind.usbUac,
        routingKnown: Boolean = true,
        caps: UsbDacCaps? = UsbDacCaps(pcmRates = null, hasRawAlt = true),
        dapNativeReady: Boolean = false,
    ) = decideDsdTransport(wanted, level, sink, routingKnown, caps, dapNativeReady)

    @Test
    fun `帧率换算按各自的分频`() {
        assertEquals(176_400, DsdLevel.dsd64.dopFrameRate)
        assertEquals(352_800, DsdLevel.dsd128.dopFrameRate)
        assertEquals(705_600, DsdLevel.dsd256.dopFrameRate)
        assertEquals(1_411_200, DsdLevel.dsd512.dopFrameRate)

        assertEquals(88_200, DsdLevel.dsd64.nativeWordRate)
        assertEquals(176_400, DsdLevel.dsd128.nativeWordRate)
        assertEquals(352_800, DsdLevel.dsd256.nativeWordRate)
        assertEquals(705_600, DsdLevel.dsd512.nativeWordRate)
    }

    @Test
    fun `不是 DSD 时一律走 PCM`() {
        val d = decide(DsdTransport.native, level = null)
        assertEquals(DsdTransport.pcm, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `意图是 PCM 时不去碰 1-bit`() {
        val d = decide(DsdTransport.pcm)
        assertEquals(DsdTransport.pcm, d.transport)
        assertFalse(d.isFallback)
    }

    @Test
    fun `通路还没测到时不冒险`() {
        val d = decide(DsdTransport.dop, routingKnown = false)
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.NotMeasured, d.reason)
    }

    @Test
    fun `DAP 内置 DAC 没实测过时不盲试 Native——退 PCM 并说明`() {
        // 私有 audio_format_t 建轨失败可能是静音、也可能是 HAL 崩；没实测就不碰。
        // 内置 DAC 没有 UAC 描述符可读，所以 caps 恒为 null。
        //
        // **不再退 DoP**：DoP 要 24 bit 帧 + 逐字节保真，而内置 DAC 只认私有 format；
        // 送不进去就落到系统混音，帧标记被 float 音量乘法改掉 —— 实测听感是
        // 「歌能听见但一直有白噪」。宁可给干净 PCM。
        val d = decide(
            DsdTransport.native,
            sink = SinkKind.dsdDirect,
            caps = null,
            dapNativeReady = false,
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.DapNotMeasured, d.reason)
    }

    @Test
    fun `DAP 内置 DAC 实测通过后 Native 成立`() {
        val d = decide(
            DsdTransport.native,
            sink = SinkKind.dsdDirect,
            caps = null,
            dapNativeReady = true,
        )
        assertEquals(DsdTransport.native, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `DAP 内置 DAC 上 DoP 不可用——PCM 端口拿不到，只会落进 float 混音器`() {
        // 这条改过两次，两次都不是猜的，而是实测推翻了上一版：
        //  · 最早：一律降 PCM，理由是"内置 DAC 只认私有 format"（当时没有 PCM 端口）。
        //  · 中间一版：以为有 DIRECT PCM 端口就成立，于是放行 DoP —— 结果变成**纯噪音**。
        //  · 现在：实测证明 PCM 格式的 DIRECT 请求被 policy 静默降级到 deep_buffer
        //    （`AudioFlinger: requested flags (00000008) and output flags (00000008)`），
        //    轨落在 176400 / PCM_FLOAT 的混音线程上，`0x05/0xFA` 标记被 float 乘法改写。
        //    附加伤害：那次建流把共享输出重配成 176400 且不恢复，之后每首普通歌都被重采样。
        //
        // 判据不是"有没有 PORT"，而是"能不能拿到**逐字节保真**的端口"—— 拿不到就不能放行。
        val d = decide(DsdTransport.dop, sink = SinkKind.dsdDirect, caps = null)
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.PathNotBitExact, d.reason)
    }

    @Test
    fun `AAudio 独占不算逐字节保真——那要看回读结果`() {
        // `isBitExact` 只认 usbDirect / dapDirect。AAudio 是否保真由 `AaudioSink`
        // 校验回读率与格式得出，是运行时结论，不能写成静态属性。
        val d = decide(DsdTransport.dop, sink = SinkKind.oboe)
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.PathNotBitExact, d.reason)
    }

    @Test
    fun `DoP 帧在 AAudio 独占探测成立时成立`() {
        val d = decideDsdTransport(
            wanted = DsdTransport.dop,
            level = DsdLevel.dsd64,
            sink = SinkKind.oboe,
            routingKnown = true,
            caps = null,
            aaudioDopReady = true,
        )
        assertEquals(DsdTransport.dop, d.transport)
        assertEquals(null, d.reason)
    }

    @Test
    fun `DoP 帧率没被探测判成独占时不许走 AAudio`() {
        val d = decideDsdTransport(
            wanted = DsdTransport.dop,
            level = DsdLevel.dsd64,
            sink = SinkKind.oboe,
            routingKnown = true,
            caps = null,
            aaudioDopReady = false,
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.PathNotBitExact, d.reason)
    }

    @Test
    fun `native 永远不走 AAudio——它只有私有 format`() {
        val d = decideDsdTransport(
            wanted = DsdTransport.native,
            level = DsdLevel.dsd64,
            sink = SinkKind.oboe,
            routingKnown = true,
            caps = null,
            aaudioDopReady = true,
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.PathNotBitExact, d.reason)
    }

    @Test
    fun `要 native 但私有 format 不可用时退到 DoP over AAudio`() {
        val d = resolveDsdChain(
            wanted = DsdTransport.native,
            level = DsdLevel.dsd64,
            sink = SinkKind.oboe,
            routingKnown = true,
            caps = null,
            dapNativeReady = false,
            aaudioDopReady = true,
        )
        assertEquals(DsdTransport.dop, d.transport)
    }

    @Test
    fun `系统通路会改写 DoP 帧标记`() {
        val d = decide(DsdTransport.dop, sink = SinkKind.audioTrack)
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.PathNotBitExact, d.reason)
    }

    // ── 通路判定：用户意图 + 实测 ──────────────────────────────────────────────

    @Test
    fun `内置 DAC 实测成立时 dsdSinkFor 给 dsdDirect`() {
        assertEquals(
            SinkKind.dsdDirect,
            dsdSinkFor(usbExclusive = false, measured = SinkKind.audioTrack, dapReady = true),
        )
    }

    @Test
    fun `没实测到就落 audioTrack`() {
        assertEquals(
            SinkKind.audioTrack,
            dsdSinkFor(usbExclusive = false, measured = SinkKind.audioTrack, dapReady = false),
        )
    }

    @Test
    fun `实测通过的内置 DAC 不因为路由还没上报而降级`() {
        // **这条挡的是一个真实的顺序 bug。**
        //
        // 判定函数里 `routingKnown` 曾经排在 `dapDirect` 分支之前：启动后第一次判定时
        // 路由还没上报（`_routing == null`），于是直接判 PCM —— 用户选了 native、
        // 探测也实测通过，输出却显示「DSD → PCM」，而且再无机会纠正
        // 因为 PCM 那条路不会失败、不会触发重建。
        //
        // 内置 DAC 的保真是**探测证明**的（真开流 + 持续排空），不依赖路由上报。
        val d = decide(
            DsdTransport.native,
            sink = SinkKind.dsdDirect,
            routingKnown = false,
            caps = null,
            dapNativeReady = true,
        )
        assertEquals(DsdTransport.native, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `系统通路仍然要求先测到路由`() {
        // 反例：别的通路的保真只能由路由上报确认，没上报就必须降（保持原语义）。
        val d = decide(DsdTransport.dop, sink = SinkKind.audioTrack, routingKnown = false)
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.NotMeasured, d.reason)
    }

    @Test
    fun `内置 DAC 没实测过时，路由未上报也照实说没测到`() {
        val d = decide(
            DsdTransport.native,
            sink = SinkKind.dsdDirect,
            routingKnown = false,
            caps = null,
            dapNativeReady = false,
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.DapNotMeasured, d.reason)
    }

    @Test
    fun `USB 独占开启时 dsdSinkFor 不改写实测值`() {
        assertEquals(
            SinkKind.usbUac,
            dsdSinkFor(usbExclusive = true, measured = SinkKind.usbUac, dapReady = true),
        )
    }

    @Test
    fun `AAudio 独占当前不当作保真通路`() {
        val d = decide(DsdTransport.native, sink = SinkKind.oboe)
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.PathNotBitExact, d.reason)
    }

    @Test
    fun `设备能力未知时 DoP 仍可试`() {
        // DoP 的帧率由开流时的 SET_CUR 裁决，未知不等于不支持
        val d = decide(DsdTransport.dop, caps = null)
        assertEquals(DsdTransport.dop, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `设备能力未知时 Native 降 DoP 并说明`() {
        // raw alt 存不存在是硬事实，未知不能猜：猜错会把 PCM 灌进 raw 通道出满幅噪声
        val d = decide(DsdTransport.native, caps = null)
        assertEquals(DsdTransport.dop, d.transport)
        assertEquals(DsdDowngradeReason.DeviceUnknown, d.reason)
    }

    @Test
    fun `DoP 帧率在声明里时成立`() {
        val d = decide(
            DsdTransport.dop,
            caps = UsbDacCaps(pcmRates = setOf(44_100, 176_400)),
        )
        assertEquals(DsdTransport.dop, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `DoP 帧率不在声明里时退 PCM`() {
        val d = decide(
            DsdTransport.dop,
            level = DsdLevel.dsd256,
            caps = UsbDacCaps(pcmRates = setOf(176_400, 352_800)),
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.FrameRateUnsupported, d.reason)
    }

    @Test
    fun `设备没声明 PCM 率时按可以试处理`() {
        // 描述符残缺很常见，拿"没声明"代理"做不到"会误伤这类设备
        val d = decide(DsdTransport.dop, caps = UsbDacCaps(pcmRates = null))
        assertEquals(DsdTransport.dop, d.transport)
    }

    @Test
    fun `Native 有 raw 通道且支持该 word 率时成立`() {
        val d = decide(
            DsdTransport.native,
            level = DsdLevel.dsd256,
            caps = UsbDacCaps(hasRawAlt = true, rawRates = setOf(176_400, 352_800)),
        )
        assertEquals(DsdTransport.native, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `Native 没有 raw 通道时降到 DoP`() {
        val d = decide(
            DsdTransport.native,
            caps = UsbDacCaps(pcmRates = setOf(176_400), hasRawAlt = false),
        )
        assertEquals(DsdTransport.dop, d.transport)
        assertEquals(DsdDowngradeReason.NoRawAlt, d.reason)
    }

    @Test
    fun `Native 没有 raw 通道且 DoP 也不可行时退 PCM`() {
        val d = decide(
            DsdTransport.native,
            level = DsdLevel.dsd512,
            caps = UsbDacCaps(pcmRates = setOf(176_400, 352_800), hasRawAlt = false),
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.FrameRateUnsupported, d.reason)
    }

    @Test
    fun `Native 的 word 率超出 raw 声明时降到 DoP`() {
        // DSD512 的 word 率是 705.6k，超过很多小尾巴 raw alt 的上限；
        // 但它的 DoP 帧率 1411.2k 在这台设备上可行，所以应该落到 DoP 而不是 PCM
        val d = decide(
            DsdTransport.native,
            level = DsdLevel.dsd512,
            caps = UsbDacCaps(
                pcmRates = setOf(176_400, 1_411_200),
                hasRawAlt = true,
                rawRates = setOf(176_400, 352_800),
            ),
        )
        assertEquals(DsdTransport.dop, d.transport)
        assertEquals(DsdDowngradeReason.NoRawAlt, d.reason)
    }

    @Test
    fun `raw alt 没声明率时按可以试处理`() {
        val d = decide(
            DsdTransport.native,
            caps = UsbDacCaps(hasRawAlt = true, rawRates = emptySet()),
        )
        assertEquals(DsdTransport.native, d.transport)
    }

    @Test
    fun `DoP 载波上限之外的档位不试，直接退 PCM`() {
        // 载波只到 DSD128（5.6448M）→ DSD256 连帧都送不出去，试也白试
        val d = decide(
            DsdTransport.dop,
            level = DsdLevel.dsd256,
            caps = UsbDacCaps(pcmRates = null, hasRawAlt = false, dopMaxBitRate = 5_644_800),
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.FrameRateUnsupported, d.reason)
    }

    @Test
    fun `DoP 载波上限之内的档位照常成立`() {
        val d = decide(
            DsdTransport.dop,
            level = DsdLevel.dsd128,
            caps = UsbDacCaps(pcmRates = null, hasRawAlt = false, dopMaxBitRate = 5_644_800),
        )
        assertEquals(DsdTransport.dop, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `载波上限没读到时按可以试处理`() {
        val d = decide(
            DsdTransport.dop,
            level = DsdLevel.dsd512,
            caps = UsbDacCaps(pcmRates = null, hasRawAlt = false, dopMaxBitRate = null),
        )
        assertEquals(DsdTransport.dop, d.transport)
    }

    @Test
    fun `USB 直连上载波上限同样否决 DoP`() {
        val d = resolveUsbDsdTransport(
            wanted = DsdTransport.dop,
            level = DsdLevel.dsd256,
            caps = UsbDacCaps(pcmRates = null, hasRawAlt = false, dopMaxBitRate = 5_644_800),
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.FrameRateUnsupported, d.reason)
    }

    @Test
    fun `只往下降不往上升`() {
        // 用户选 DoP，即便设备有 raw 通道也不该升到 Native
        val d = decide(
            DsdTransport.dop,
            caps = UsbDacCaps(pcmRates = setOf(176_400), hasRawAlt = true),
        )
        assertEquals(DsdTransport.dop, d.transport)
        assertTrue(d.transport != DsdTransport.native)
    }

    // ── 降级链：Native 必须经过 DoP 才落到 PCM ──

    private fun chain(
        wanted: DsdTransport,
        level: DsdLevel? = DsdLevel.dsd64,
        sink: SinkKind = SinkKind.usbUac,
        routingKnown: Boolean = true,
        caps: UsbDacCaps? = UsbDacCaps(pcmRates = null, hasRawAlt = true),
        failed: Set<DsdTransport> = emptySet(),
    ) = resolveDsdChain(wanted, level, sink, routingKnown, caps) { it in failed }

    @Test
    fun `Native 没有 raw 通道时落到 DoP 而不是 PCM`() {
        val d = chain(
            DsdTransport.native,
            caps = UsbDacCaps(pcmRates = null, hasRawAlt = false),
        )
        assertEquals(DsdTransport.dop, d.transport)
        assertEquals(DsdDowngradeReason.NoRawAlt, d.reason)
    }

    @Test
    fun `Native 这个档位试失败过也落到 DoP`() {
        val d = chain(DsdTransport.native, failed = setOf(DsdTransport.native))
        assertEquals(DsdTransport.dop, d.transport)
        assertEquals(DsdDowngradeReason.TransportFailed, d.reason)
    }

    @Test
    fun `Native 与 DoP 都失败才是 PCM`() {
        val d = chain(
            DsdTransport.native,
            failed = setOf(DsdTransport.native, DsdTransport.dop),
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.TransportFailed, d.reason)
    }

    @Test
    fun `DoP 帧率设备不收时才落 PCM`() {
        val d = chain(
            DsdTransport.native,
            level = DsdLevel.dsd512,
            caps = UsbDacCaps(pcmRates = setOf(176_400, 352_800), hasRawAlt = false),
        )
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.FrameRateUnsupported, d.reason)
    }

    @Test
    fun `意图成立时没有降级原因`() {
        val d = chain(DsdTransport.native)
        assertEquals(DsdTransport.native, d.transport)
        assertNull(d.reason)
    }

    @Test
    fun `通路不保真时两条都是 PCM`() {
        // DoP 也要逐字节保真，通路不成立就没得选 —— 但在结论上仍报通路原因
        val d = chain(DsdTransport.native, sink = SinkKind.audioTrack)
        assertEquals(DsdTransport.pcm, d.transport)
        assertEquals(DsdDowngradeReason.PathNotBitExact, d.reason)
    }
}

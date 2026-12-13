package com.annieplayer.annie_music.kt.core.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import com.annieplayer.annie_music.kt.core.audio.dap.DapDirectOutput
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import com.annieplayer.annie_music.kt.core.audio.dsp.PcmResamplerAudioProcessor
import com.annieplayer.annie_music.kt.core.audio.dsp.TuningAudioProcessor
import com.annieplayer.annie_music.kt.core.audio.ffmpeg.FfmpegAudioRenderer

/**
 * 自定义 RenderersFactory：DSP 放在 AudioSink 外层，时钟/位置仍交给 DefaultAudioSink。
 */
@OptIn(UnstableApi::class)
class AnnieRenderersFactory(context: Context) : DefaultRenderersFactory(context) {

    val tuning = TuningAudioProcessor()
    val resampler = PcmResamplerAudioProcessor()

    var routeProvider: (() -> AudioRoute?)? = null

    var policyProvider: (() -> PlaybackPolicy)? = null

    private fun policy(): PlaybackPolicy = policyProvider?.invoke() ?: PlaybackPolicy()

    /**
     * **这一次 configure 要什么**（通路意图 / DSD 传输方式 / 要不要 raw alt / 传输标签）。
     *
     * 以前这里是三个独立的 lambda（`dsdTransportTag` / `rawDsdActive` / `nativeDsdActive`），
     * 各读各的全局量，sink 又在 configure 里读了好几次 —— 两次读之间主线程翻面就会
     * 让同一首歌的两半走不同 alt。现在只给一个**取值函数**，由 sink 在 configure 开头
     * 取一次快照（见 [OutputRequest]）。
     */
    var outputRequest: (() -> OutputRequest)? = null

    /** 实际生效通路 / 降级原因 / 端点位深：播放层写进 `AudioOutputStatus` */
    var onSinkRouting: ((SinkKind, DowngradeNotice?, Int) -> Unit)? = null

    /**
     * DAP 内置 DAC 直通的开流入口（`null` = 这台机器不走这条路）。
     *
     * 由 `MediaPlayerBackend` 注入：它知道实测结论（`DapCapability`）与用户选了什么，
     * 这里只负责把 `Format` 递过去。返回 `null` 就继续走系统通路。
     */
    internal var dapOpener: ((androidx.media3.common.Format) -> DapDirectOutput?)? = null

    internal var usbdacDirect: ((androidx.media3.common.Format) -> UsbdacOpen)? = null

    internal var dapNativeReady: (() -> Boolean)? = null

    /**
     * 内置 DAC 这条流**这次没开成**（`dapOpener` 返回了 null，或 `open()` 失败，或 raw 帧
     * 根本没有消费者）。
     *
     * 三种情况其实是同一件事：这一档的 native 现在走不了。由播放层记住并按 PCM 重建音源，
     * 否则每首歌都会再撞一次 —— 而撞的代价是满幅噪声。
     */
    internal var onDapOpenFailed: (() -> Unit)? = null

    /**
     * 立刻拆掉内置 DAC 那条流（并让厂商 HAL 复位回 PCM）。
     *
     * 由播放层在**切到非 DSD 曲目之前**调用：DSD 流只 pause 不 release 时，厂商 HAL
     * 会一直停在 DSD 模式，之后每首 PCM 都被重采样到它的 hwRate（实测 176.4 kHz）。
     */
    internal var releaseDapNow: (() -> Unit)? = null

    var pendingAudioUs: (() -> Long)? = null

    init {
        setEnableAudioFloatOutput(true)
        setEnableDecoderFallback(true)
    }

    @Suppress("DEPRECATION") // setAudioCapabilities 在 Media3 1.4.1 已废弃但仍在用（见下方说明）
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        /**
         * **float 是这条链上唯一既可行又正确的选择**（结论来自实测，不是偏好）。
         *
         * 曾经试过"蓝牙下关掉 float、改交 24 Bit 整数"，因为直觉上 a2dp 是整数链路
         * （`PCM_24_BIT_PACKED`），float 进去要被 AudioFlinger 再转一次。实测把这个
         * 方案否决了，两个独立原因：
         *
         * 1. **24 Bit 整数到不了 AudioTrack**。Media3 1.4.1 的 `setAudioCapabilities`
         *    已废弃且实测不生效，`DefaultAudioSink` 用自带默认能力（本机只报 PCM_16），
         *    于是 `setEnableFloatOutput(false)` 之后 24 会被插一层 `ToInt16`
         *    —— `dumpsys media.audio_flinger` 实测 track 从 `0x5`(FLOAT) 变成
         *    **`0x1`(PCM_16)**，白掉 8 位。这比 float 差得多。
         * 2. **AudioFlinger 内部本来就是 float 混合**，出口才 `ditherAndClamp` 到
         *    `PCM_24_BIT_PACKED`。所以交 float 是**零额外损失**；交整数反而要多一次
         *    int→float 进混合、再 clamp 回去。float 才是"少转一次"的那条路。
         *
         * 所以这里不再按路由分支 —— 分支要成立，前提是 Media3 允许我们选轨道编码，
         * 而它不给这个入口。`floatOk` 因此恒等于传入值。
         */
        val floatOk = enableFloatOutput

        val silence = SilenceSkippingAudioProcessor().apply { setEnabled(false) }
        val chain = DefaultAudioSink.DefaultAudioProcessorChain(
            arrayOf<androidx.media3.common.audio.AudioProcessor>(),
            silence,
            SonicAudioProcessor(),
        )
        val base = androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(context)
        /**
         * 向 Media3 声明本应用**真的能拿到**的编码。
         *
         * 判据分两层，实测优先：
         * 1. `AudioDirectProbe.sinkDepth()` —— 真建一次 float / 24 / 16 的 AudioTrack，
         *    谁建得出来就是谁。本机 `AudioCapabilities` 只报 PCM_16（它是个启发式），
         *    但 float 轨实际建得出来、AudioFlinger 主线程的 processing format 也是
         *    `PCM_FLOAT`；只信它会白白把整条链压到 16 bit。
         * 2. 探针还没跑过（冷启动早期）才退回 `AudioCapabilities` 的自述。
         *
         * 24bit 之所以要 `SDK_INT >= S`：`ENCODING_PCM_24BIT_PACKED` 是 API 31 才有的
         * AudioTrack 编码；声明了却建不出来会直接整首播不了（老坑）。
         */
        // 建 sink 时就把「本机 sink 到底能做到几位」实测出来（只测一次，几毫秒）。
        // 不能等后台探测：这里要拿它决定声明哪些编码，漏了 float 的话，
        // 我们的处理器即便输出 float，Media3 也会插 ToInt16 把链压回 16 bit。
        val probed = AudioDirectProbe.ensureSinkDepth()
        val canFloat = if (probed > 0) {
            probed >= 32
        } else {
            base.supportsEncoding(androidx.media3.common.C.ENCODING_PCM_FLOAT)
        }
        // 24 bit：**探测失败不能成为禁掉它的理由**。
        //
        // `ENCODING_PCM_24BIT_PACKED` 是 API 31 起的标准编码，AOSP 的 HAL 都支持；
        // 而 DSD 转 PCM 的输出正好是 24 bit —— 少了它，`MediaCodecAudioRenderer`
        // 会判定格式不支持、直接**不启用渲染器**，于是数据只进不出：
        // loader 无限预读（实测 0.34 秒读进 216 MB），Java 堆撑爆后崩在
        // ExoPlayer 的位置上报上。这是 DSD 专属崩溃的真正成因。
        val can24 = if (probed > 0) probed >= 24 else true
        val encodings = buildList {
            add(androidx.media3.common.C.ENCODING_PCM_16BIT)
            if (canFloat) add(androidx.media3.common.C.ENCODING_PCM_FLOAT)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && can24) {
                add(androidx.media3.common.C.ENCODING_PCM_24BIT)
            }
        }.toIntArray()
        val capabilities = androidx.media3.exoplayer.audio.AudioCapabilities(
            encodings,
            base.maxChannelCount.coerceAtLeast(2),
        )
        val delegateBuilder = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(floatOk)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessorChain(chain)
        // `setAudioCapabilities` 在 Media3 1.4.1 已 deprecated（编译期 warning），
        // 且实测它并没有让 float 生效 —— 真正决定 track 编码的是上游
        // `Format.pcmEncoding` + `enableFloatOutput`。所以位深由
        // `PcmResamplerAudioProcessor` 声明（蓝牙取 codec 协商值并封顶 24，其余交 float），
        // 这里仍如实上报能力，作为 Media3 选择轨编码时的上界。
        delegateBuilder.setAudioCapabilities(capabilities)
            .setAudioProcessorChain(chain)
        val delegate = delegateBuilder.build()
        val request = { outputRequest?.invoke() ?: OutputRequest.Conservative }
        val sink = AnnieAudioSink(
            systemSinkFactory = { delegate },
            onRouting = { path, notice, depth -> onSinkRouting?.invoke(path, notice, depth) },
            request = request,
            dapOpener = { format -> dapOpener?.invoke(format) },
            sinkRequest = { format ->
                val plan = policy()
                val want = request()
                SinkRequest(
                    route = routeProvider?.invoke() ?: AudioRoute.other,
                    usbExclusive = plan.usbExclusive,
                    rawFrames = want.rawFrames,
                    dsdNativeAvailable = dapNativeReady?.invoke() == true,
                    aaudioExclusiveAvailable = if (want.dopFrames) {
                        want.aaudioDopExclusive
                    } else {
                        want.aaudioExclusive
                    },
                    dopFrames = want.dopFrames,
                )
            },
            rawUnroutable = { onDapOpenFailed?.invoke() },
            usbdacDirect = { format -> usbdacDirect?.invoke(format) ?: UsbdacOpen.NotApplicable },
        )
        return PcmAudioSink(
            sink,
            tuning,
            resampler,
            rawPassthrough = { request().rawFrames },
        ).also {
            pendingAudioUs = { sink.pendingAudioUs }
            releaseDapNow = { sink.releaseDap() }
        }
    }

    /**
     * FLAC 走自研软解 Renderer（列表第一位），其它格式保持 MediaCodec。
     *
     * `DecoderAudioRenderer` 的格式支持是逐曲判断的：非 FLAC 返回 unsupported，
     * ExoPlayer 会自然落到后面的 `MediaCodecAudioRenderer`，不需要额外分支。
     *
     * ## 这里**不再有**「让位给 offload」的判定
     *
     * 以前 `FfmpegAudioRenderer` 带一个 `yieldForOffload` 回调：满足条件就把压缩帧交给
     * `MediaCodecAudioRenderer` 走 offload 直通。offload 已整条删除，于是这里只有一条解码路径
     * —— **压缩帧一律由我们自己的 ffmpeg 解**。
     *
     * 这也顺手解决了一个历史问题：以前"同一首歌两次播放表现不一致"，就是因为让位与否
     * 随路由/探测状态变化（比如 MediaCodec 的 flac 解码器在 seek 之后不再出帧）。
     * 现在没有这个变量了。
     */
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: android.os.Handler,
        eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
        out: ArrayList<androidx.media3.exoplayer.Renderer>,
    ) {
        out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
    }
}

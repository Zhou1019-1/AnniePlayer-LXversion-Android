package com.annieplayer.annie_music.kt.core.audio.ffmpeg

import android.net.Uri
import com.annieplayer.annie_music.kt.data.local.LocalLibraryStore
import java.io.File

/**
 * 本地文件「走不走 ffmpeg 全链路」的判定（**唯一一处**）。
 *
 * ## 为什么本地文件**一律**走全链路
 *
 * 全链路 = ffmpeg 自己解封装 + 解码 + 重采样，Media3 只保留时间轴 / 缓冲 / 输出。
 * 相比「Media3 解封装 + ffmpeg 解码」，它多出来的两个好处都是硬需求：
 *
 * 1. **seek 是 O(1)**。Media3 的 `FlacExtractor` 不解析 SEEKTABLE，定位靠
 *    `FlacBinarySearchSeeker` 二分，而二分每一步是 `skipFully()` —— **读进来再丢掉**。
 *    一次远跳要读掉十几到几十 MB，冷缓存下几百毫秒；`av_seek_frame` 只是 `avio_seek`。
 *    Media3 的 `ApeExtractor` / `WavPackExtractor` / `TtaExtractor` 同样是读+丢。
 * 2. **只有一套重采样实现**。两条链的重采样器不同（Media3 AudioProcessor vs ffmpeg swr），
 *    同一首歌走哪条链声音就不一样 —— 这正是「同一首 flac 有时好听有时不好听」的来源。
 *
 * 代价：本地文件的解封装不再由 Media3 做，`MediaMetadata` 仍来自 MediaItem，时长由
 * `FfmpegLocalExtractor.init()` 从 native 回报，不受影响。
 *
 * ## 三种情况**不能**走全链路（每一类都有确定的原因，不是保守）
 *
 * - **没有真实文件路径**：native 按路径读文件。`content://` 的 `Uri.path` 是
 *   `/external/audio/media/123` 这种逻辑路径，open 必然失败 —— 那会把「本来能放」变成
 *   「放不了」，所以只认 `file://`。
 * - **native 不可用**（`libanniedsp.so` 没加载 / 没有 ffmpeg）：只能退回 Media3。
 * - **源位深超过 24 bit**（32bit int / float 的 wav、flac）：native 侧只有 16/24 两个输出
 *   档位，走全链路等于截断。这类文件留在 Media3 直通（`audio/raw` 原样到 sink），
 *   **不拿「统一」换降级**。等 native 支持 32bit float 输出再合并。
 *
 * 判据本身是纯函数 [fullChainPathFor]（依赖全部注入），可单测。
 */
internal object FfmpegLocalRoute {

    /** native 侧能吐的最高位深；超过它的源不走全链路（会截断） */
    const val MAX_NATIVE_BITS: Int = 24

    /** 这一首要用的真实文件路径；空 = 不走全链路，交给 Media3 */
    fun fullChainPath(url: String): String = fullChainPathFor(
        url = url,
        nativeAvailable = NativeFfmpegDemux.isAvailable(),
        resolvePath = { runCatching { Uri.parse(it).path }.getOrNull().orEmpty() },
        isReadable = { runCatching { File(it).canRead() }.getOrDefault(false) },
        bitDepthOf = { LocalLibraryStore.trackOf(it)?.bitDepth ?: 0 },
    )

    /** 输出位深：蓝牙链路物理 16bit；否则跟随源（16bit 源不白抬到 24），未知按 24 */
    fun outputBits(path: String, prefer24: Boolean): Int {
        if (!prefer24) return NativeFfmpegDemux.BITS_16
        val meta = LocalLibraryStore.trackOf(path)
        if (meta != null && meta.bitDepth in 1..16) return NativeFfmpegDemux.BITS_16
        return NativeFfmpegDemux.BITS_24
    }
}

internal fun fullChainPathFor(
    url: String,
    nativeAvailable: Boolean,
    resolvePath: (String) -> String,
    isReadable: (String) -> Boolean,
    bitDepthOf: (String) -> Int,
): String {
    if (!nativeAvailable) return ""
    if (!url.startsWith("file://", ignoreCase = true)) return ""
    val path = resolvePath(url)
    if (path.isEmpty()) return ""
    if (!isReadable(path)) return ""
    if (bitDepthOf(path) > FfmpegLocalRoute.MAX_NATIVE_BITS) return ""
    return path
}

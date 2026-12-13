package com.annieplayer.annie_music.kt.core.audio

/**
 * 「这一轮整首预热还要不要继续」—— 唯一判据，纯函数。
 *
 * 两个条件都必须成立：
 * 1. **代际号没变**：有人显式 `_cancelFullCacheWarm()`（切歌、退出、让路下载）。
 * 2. **目标 URL 还是它**：`_setSource` 每次切歌都会改写"预热只许服务哪个 URL"，
 *    预热任务在每一块数据上比对。
 *
 * 第二条是**安全网**：`CacheWriter.cache()` 是阻塞读，`Job.cancel()` 打断不了它，
 * 只靠代际号的话，"某条路径漏了一次取消"就等于旧任务一路把上一首下完、和当前播放抢带宽。
 * 有了 URL 归属，任何路径漏取消都只会在下一块数据处自己退出。
 */
internal fun warmStillWanted(
    generation: Int,
    currentGeneration: Int,
    target: String,
    currentTarget: String?,
): Boolean = generation == currentGeneration && currentTarget == target

package com.annieplayer.annie_music.kt.core.audio.umcrypto

object UmCryptoFailure {

    fun message(
        descriptor: UmCryptoDescriptor?,
        hasEkey: Boolean,
        nativeAvailable: Boolean,
        reason: String? = null,
    ): String {
        if (!nativeAvailable) {
            return "无法播放加密音频：当前安装包缺少解密组件 libumcrypto.so"
        }
        if (descriptor == null) {
            return "无法播放：文件既不是已知的明文音频，也不是可识别的加密格式"
        }
        val format = descriptor.formatId
        val keyPresent = hasEkey || descriptor.hasEmbeddedKey
        if (!keyPresent) {
            return "插件返回的是加密音频（$format）但没有携带 ekey：" +
                "请在音源里把 ekey 拼到 URL 末尾（#ekey=…），或换一个已适配的音源"
        }
        val detail = reason?.takeIf { it.isNotBlank() }
            ?: "ekey 与文件不匹配，或该格式尚未支持"
        return "加密音频解密失败（$format）：$detail"
    }
}

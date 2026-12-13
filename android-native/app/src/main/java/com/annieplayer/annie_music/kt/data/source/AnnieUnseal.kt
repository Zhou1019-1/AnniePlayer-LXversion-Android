package com.annieplayer.annie_music.kt.data.source

import android.util.Log

/**
 * 安妮独家「加密容器」插件的解封器（Android 侧）。
 *
 * 两类插件并存，都必须能用：
 *  - **普通混淆插件**（明文 JS）：[isSealed] 为 false，[maybeDecrypt] 原样返回，老路径一个字节都不动；
 *  - **加密容器插件**：标识块里有 `#@ecy ANNIEPLG/2`，正文是单行 `/*BASE64:…*/` 容器，
 *    交给 `libannie_unseal.so` 解出明文再送进 QuickJS。
 *
 * 为什么用 .so 而不是 exec 可执行文件：Android 10+ 对 App 私有目录有 W^X 限制，
 * dlopen 不受影响；而且 QuickJS 是在 Kotlin 线程里同步要明文，起进程/管道反而更绕。
 * 密码学实现不能放 Kotlin（APK 里 dex 是明码），所以逻辑全在 native。
 */
object AnnieUnseal {

    private const val TAG = "AnnieUnseal"

    /** 容器正文标记（与密封工具产出一致） */
    private const val MARK = "/*BASE64:"

    /** 标头标记：`#@ecy` 或 `#@ecy ANNIEPLG/2` */
    private val ecyLine = Regex("(?m)^#@ecy(?:\\s+(\\S+))?\\s*$")

    private val loaded: Boolean by lazy {
        try {
            System.loadLibrary("annie_unseal")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "解密组件未加载：${t.message}")
            false
        }
    }

    /** 是否加密容器插件（标头标记优先，容器正文兜底） */
    fun isSealed(script: String): Boolean {
        val head = if (script.length > 4096) script.substring(0, 4096) else script
        return ecyLine.containsMatchIn(head) || script.contains(MARK)
    }

    /** 白盒表指纹（与桌面 `annie-unseal.exe --fp` 对比，确认同源） */
    fun fingerprint(): String? = if (loaded) runCatching { nativeFp() }.getOrNull() else null

    /**
     * 加密容器插件 → 明文；非加密插件原样返回。
     * 解密器缺失或校验失败时**直接抛错**，不静默降级成空脚本。
     */
    fun maybeDecrypt(script: String): String {
        if (!isSealed(script)) return script
        if (!loaded) {
            throw IllegalStateException("缺少解密组件 libannie_unseal.so，无法加载加密音源")
        }
        val plain = nativeDecrypt(script.toByteArray(Charsets.UTF_8))
            ?: throw IllegalStateException("加密音源解密失败（密钥不符或文件已被篡改）")
        return String(plain, Charsets.UTF_8)
    }

    /* ---------------- JNI ---------------- */

    private external fun nativeDecrypt(input: ByteArray): ByteArray?

    private external fun nativeFp(): String?
}

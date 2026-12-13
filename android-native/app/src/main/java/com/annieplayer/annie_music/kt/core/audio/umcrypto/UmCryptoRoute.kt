package com.annieplayer.annie_music.kt.core.audio.umcrypto

import java.util.Locale

internal object UmCryptoRoute {

    private val encryptedExtensions = setOf(
        "mflac", "mflac0", "mflac2", "mflach",
        "mgg", "mgg0", "mgg1", "mgg2",
        "qmcflac", "qmcogg", "qmc0", "qmc2", "qmc3", "qmc4", "qmc6", "qmc8",
        "tkm", "bkcmp3", "bkcflac", "tm2", "tm6",
    )

    fun extensionOf(url: String): String =
        url.substringBefore('#')
            .substringBefore('?')
            .substringAfterLast('.', "")
            .lowercase(Locale.ROOT)

    fun sniffRequired(url: String, head: ByteArray, hasKey: Boolean): Boolean {
        if (hasKey) return true
        val ext = extensionOf(url)
        if (ext.isNotEmpty() && ext in encryptedExtensions) return true
        if (head.isEmpty()) return true
        return !UmCryptoProbe.looksPlain(head)
    }
}

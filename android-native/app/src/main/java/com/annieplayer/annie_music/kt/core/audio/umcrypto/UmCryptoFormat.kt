package com.annieplayer.annie_music.kt.core.audio.umcrypto

enum class UmCryptoFormat(
    val id: String,
    val label: String,
    val embeddedKey: Boolean,
) {
    Qmc("qmc2", "QQ mflac / mgg", true),
    ;

    companion object {
        fun of(id: String?): UmCryptoFormat? = entries.firstOrNull { it.id == id }

        val ids: List<String> get() = entries.map { it.id }
    }
}

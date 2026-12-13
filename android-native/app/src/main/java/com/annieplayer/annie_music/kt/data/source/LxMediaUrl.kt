package com.annieplayer.annie_music.kt.data.source

data class LxMediaUrl(
    val url: String,
    val ekey: String? = null,
) {
    val encrypted: Boolean get() = !ekey.isNullOrBlank()
}

object LxMediaUrlParser {

    private const val KEY = "ekey="

    fun parse(raw: String): LxMediaUrl {
        val text = raw.trim()
        val hash = text.indexOf('#')
        if (hash < 0) return LxMediaUrl(text)
        val base = text.substring(0, hash)
        val fragment = text.substring(hash + 1)
        if (fragment.isEmpty()) return LxMediaUrl(base)
        val value = fragment.split('&')
            .firstOrNull { it.startsWith(KEY, ignoreCase = true) }
            ?.substringAfter('=')
            ?.let { decodeUriComponent(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return LxMediaUrl(text)
        return LxMediaUrl(base, value)
    }
}

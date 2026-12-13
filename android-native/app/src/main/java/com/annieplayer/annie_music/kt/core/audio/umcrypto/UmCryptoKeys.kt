package com.annieplayer.annie_music.kt.core.audio.umcrypto

object UmCryptoKeys {

    private const val CAPACITY = 32
    private const val DEFAULT_TTL_MS = 5_400_000L

    private class Entry(val ekey: String, val expiresAt: Long)

    private val entries = object : LinkedHashMap<String, Entry>(CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > CAPACITY
    }

    fun put(url: String, ekey: String, ttlMs: Long = DEFAULT_TTL_MS) {
        val key = cleanUrl(url)
        if (key.isEmpty() || ekey.isBlank()) return
        synchronized(entries) {
            entries[key] = Entry(ekey, System.currentTimeMillis() + ttlMs.coerceAtLeast(60_000L))
        }
    }

    fun get(url: String): String? {
        val key = cleanUrl(url)
        if (key.isEmpty()) return null
        synchronized(entries) {
            val entry = entries[key] ?: return null
            if (entry.expiresAt <= System.currentTimeMillis()) {
                entries.remove(key)
                return null
            }
            return entry.ekey
        }
    }

    fun size(): Int = synchronized(entries) { entries.size }

    fun clear() = synchronized(entries) { entries.clear() }

    fun cleanUrl(url: String): String {
        val hash = url.indexOf('#')
        val withoutFragment = if (hash >= 0) url.substring(0, hash) else url
        return withoutFragment.trim()
    }
}

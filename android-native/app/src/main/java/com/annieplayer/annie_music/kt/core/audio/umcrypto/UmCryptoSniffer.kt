package com.annieplayer.annie_music.kt.core.audio.umcrypto

import android.util.Log
import com.annieplayer.annie_music.kt.data.network.globalOkHttp
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

object UmCryptoSniffer {

    private const val TAG = "UmCrypto"

    private const val HEAD_BYTES = 32
    private const val TAIL_BYTES = 1024

    private val cache = ConcurrentHashMap<String, UmCryptoDescriptor>()
    private val plain = ConcurrentHashMap.newKeySet<String>()

    internal class Range(val bytes: ByteArray, val total: Long)

    fun known(url: String): UmCryptoDescriptor? = cache[UmCryptoKeys.cleanUrl(url)]

    fun forget(url: String) {
        val key = UmCryptoKeys.cleanUrl(url)
        cache.remove(key)
        plain.remove(key)
    }

    fun sniff(url: String, userAgent: String? = null): UmCryptoDescriptor? {
        val key = UmCryptoKeys.cleanUrl(url)
        if (key.isEmpty()) return null
        if (!key.startsWith("http://", true) && !key.startsWith("https://", true)) return null
        if (isLoopback(key)) return null
        cache[key]?.let { return it }
        if (key in plain) return null

        val ekey = UmCryptoKeys.get(key)
        val head = rangeGet(key, "bytes=0-${HEAD_BYTES - 1}", userAgent)?.bytes ?: ByteArray(0)
        val tail = rangeGet(key, "bytes=-$TAIL_BYTES", userAgent)
        val total = tail?.total ?: -1L
        val tailBytes = tail?.bytes ?: ByteArray(0)

        val descriptor = UmCryptoProbe.parse(UmCrypto.probeJson(head, tailBytes, total), total)
        if (descriptor != null) {
            val merged = if (descriptor.hasEmbeddedKey) descriptor else descriptor.copy(embeddedEkey = ekey)
            cache[key] = merged
            return merged
        }
        if (ekey != null && !UmCryptoProbe.looksPlain(head)) {
            val synthetic = UmCryptoDescriptor(
                formatId = UmCryptoFormat.Qmc.id,
                footerSize = 0L,
                plainLen = total,
                embeddedEkey = ekey,
                rawJson = """{"format":"${UmCryptoFormat.Qmc.id}","footerSize":0,"plainLen":$total,"ekey":null}""",
            )
            cache[key] = synthetic
            return synthetic
        }
        plain.add(key)
        return null
    }

    private fun isLoopback(url: String): Boolean {
        val host = url.substringAfter("://", "").substringBefore('/').substringAfter('@')
            .substringBefore(':').lowercase()
        return host == "127.0.0.1" || host == "localhost" || host == "::1"
    }

    private fun rangeGet(url: String, range: String, userAgent: String?): Range? {
        val builder = Request.Builder().url(url).header("Range", range)
        if (!userAgent.isNullOrBlank()) builder.header("User-Agent", userAgent)
        return runCatching {
            globalOkHttp.newCall(builder.build()).execute().use { response ->
                if (response.code == 206) {
                    val body = response.body?.bytes() ?: ByteArray(0)
                    Range(body, totalOf(response.header("Content-Range"), body.size.toLong()))
                } else {
                    null
                }
            }
        }.onFailure { Log.w(TAG, "range $range failed: ${it.message}") }.getOrNull()
    }

    private fun totalOf(contentRange: String?, fallback: Long): Long {
        val total = contentRange?.substringAfter('/', "")?.toLongOrNull()
        return total ?: fallback
    }
}

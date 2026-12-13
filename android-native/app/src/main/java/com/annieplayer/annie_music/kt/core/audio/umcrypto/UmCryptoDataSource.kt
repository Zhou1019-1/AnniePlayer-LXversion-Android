package com.annieplayer.annie_music.kt.core.audio.umcrypto

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

class UmCryptoDataSource(
    private val upstreamFactory: DataSource.Factory,
    private val userAgent: String?,
) : DataSource {

    private var upstream: DataSource? = null
    private var handle: UmCryptoHandle? = null
    private var descriptor: UmCryptoDescriptor? = null
    private var sourceUri: Uri? = null
    private var plainPosition = 0L
    private var remainingBytes = C.LENGTH_UNSET.toLong()
    private var transferListener: TransferListener? = null
    private var prefetched: ByteArray? = null
    private var prefetchRead = 0

    val decrypted: Boolean get() = handle != null

    override fun open(dataSpec: DataSpec): Long {
        close()
        sourceUri = dataSpec.uri
        val url = dataSpec.uri.toString()
        val source = upstreamFactory.createDataSource()
        transferListener?.let { source.addTransferListener(it) }
        upstream = source
        val opened = source.open(dataSpec)
        plainPosition = dataSpec.position
        val ekey = UmCryptoKeys.get(url)
        val head = prefetch(source, opened)
        val probe = if (UmCryptoRoute.sniffRequired(url, head, !ekey.isNullOrBlank())) {
            UmCryptoSniffer.sniff(url, userAgent)
        } else {
            null
        }
        descriptor = probe
        if (probe == null) {
            prefetched = head
            prefetchRead = 0
            remainingBytes = opened
            return opened
        }
        val outcome = UmCrypto.openOrReason(probe, ekey)
        val crypto = outcome.handle ?: throw IOException(
            UmCryptoFailure.message(
                descriptor = probe,
                hasEkey = !ekey.isNullOrBlank(),
                nativeAvailable = UmCrypto.available,
                reason = outcome.reason,
            ),
        )
        handle = crypto
        remainingBytes = UmCryptoWindow.open(
            position = plainPosition,
            openedRemaining = opened,
            plainTotal = probe.plainLen,
            requested = dataSpec.length,
        )
        if (head.isNotEmpty()) {
            crypto.decryptRange(head, 0, head.size, plainPosition)
            plainPosition += head.size
            prefetched = head
            prefetchRead = 0
        }
        return remainingBytes
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val pre = prefetched
        if (pre != null && prefetchRead < pre.size) {
            val n = minOf(length, pre.size - prefetchRead)
            if (n > 0) {
                System.arraycopy(pre, prefetchRead, buffer, offset, n)
                prefetchRead += n
                remainingBytes = UmCryptoWindow.advance(remainingBytes, n)
                return n
            }
        }
        val source = upstream ?: return C.RESULT_END_OF_INPUT
        val left = remainingBytes
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val want = if (left == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), left).toInt()
        if (want <= 0) return C.RESULT_END_OF_INPUT
        val read = source.read(buffer, offset, want)
        if (read <= 0) return read
        handle?.decryptRange(buffer, offset, read, plainPosition)
        plainPosition += read
        remainingBytes = UmCryptoWindow.advance(left, read)
        return read
    }

    private fun prefetch(source: DataSource, opened: Long): ByteArray {
        val want = when {
            opened == 0L -> return ByteArray(0)
            opened == C.LENGTH_UNSET.toLong() -> PEEK_BYTES
            else -> minOf(opened, PEEK_BYTES.toLong()).toInt()
        }
        if (want <= 0) return ByteArray(0)
        val buffer = ByteArray(want)
        var got = 0
        while (got < want) {
            val n = runCatching { source.read(buffer, got, want - got) }.getOrDefault(-1)
            if (n <= 0) break
            got += n
        }
        return if (got == want) buffer else buffer.copyOf(got)
    }

    override fun getUri(): Uri? = sourceUri

    override fun close() {
        handle?.close()
        handle = null
        runCatching { upstream?.close() }
        upstream = null
        remainingBytes = C.LENGTH_UNSET.toLong()
        prefetched = null
        prefetchRead = 0
    }

    override fun addTransferListener(transferListener: TransferListener) {
        this.transferListener = transferListener
        upstream?.addTransferListener(transferListener)
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val userAgent: String? = null,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = UmCryptoDataSource(upstreamFactory, userAgent)
    }

    internal companion object {
        const val PEEK_BYTES: Int = 32
    }
}

internal object UmCryptoWindow {

    const val UNKNOWN = -1L

    fun open(position: Long, openedRemaining: Long, plainTotal: Long, requested: Long): Long {
        val available = if (plainTotal < 0) {
            openedRemaining
        } else {
            (plainTotal - position).coerceAtLeast(0L)
        }
        return when {
            requested != UNKNOWN && available != UNKNOWN -> minOf(requested, available)
            available != UNKNOWN -> available
            else -> requested
        }
    }

    fun advance(remaining: Long, read: Int): Long =
        if (remaining == UNKNOWN) UNKNOWN else (remaining - read).coerceAtLeast(0L)
}

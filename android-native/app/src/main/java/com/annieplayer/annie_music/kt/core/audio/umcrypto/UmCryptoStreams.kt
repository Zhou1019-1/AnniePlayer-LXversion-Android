package com.annieplayer.annie_music.kt.core.audio.umcrypto

import java.io.Closeable
import java.io.IOException
import java.io.InputStream

object UmCryptoStreams {

    class Wrapped internal constructor(
        val stream: InputStream,
        val plainLength: Long,
        val descriptor: UmCryptoDescriptor?,
        private val handle: UmCryptoHandle?,
    ) : Closeable {
        val decrypted: Boolean get() = descriptor != null

        override fun close() {
            runCatching { stream.close() }
            handle?.close()
        }
    }

    fun wrap(url: String, input: InputStream, total: Long, userAgent: String? = null): Wrapped {
        val probe = UmCryptoSniffer.sniff(url, userAgent)
            ?: return Wrapped(input, total, null, null)
        val ekey = UmCryptoKeys.get(url)
        val outcome = UmCrypto.openOrReason(probe, ekey)
        val handle = outcome.handle ?: throw IOException(
            UmCryptoFailure.message(
                descriptor = probe,
                hasEkey = !ekey.isNullOrBlank(),
                nativeAvailable = UmCrypto.available,
                reason = outcome.reason,
            ),
        )
        val limit = if (probe.plainLen >= 0) {
            probe.plainLen
        } else {
            (total - probe.footerSize).coerceAtLeast(0L)
        }
        return Wrapped(UmCryptoInputStream(input, handle, limit), limit, probe, handle)
    }
}

class UmCryptoInputStream(
    private val upstream: InputStream,
    private val handle: UmCryptoHandle,
    private val plainLength: Long,
) : InputStream() {

    private var position = 0L
    private var scratch = ByteArray(0)

    private fun remaining(): Long = (plainLength - position).coerceAtLeast(0L)

    override fun read(): Int {
        val one = ByteArray(1)
        val read = read(one, 0, 1)
        return if (read <= 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val left = remaining()
        if (left == 0L) return -1
        val want = minOf(length.toLong(), left).toInt()
        if (offset == 0 && want == buffer.size) {
            val read = upstream.read(buffer, 0, want)
            if (read <= 0) return read
            handle.decryptRange(buffer, 0, read, position)
            position += read
            return read
        }
        if (scratch.size < want) scratch = ByteArray(want)
        val read = upstream.read(scratch, 0, want)
        if (read <= 0) return read
        handle.decryptRange(scratch, 0, read, position)
        System.arraycopy(scratch, 0, buffer, offset, read)
        position += read
        return read
    }

    override fun available(): Int = remaining().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    override fun close() {
        runCatching { upstream.close() }
        handle.close()
    }
}

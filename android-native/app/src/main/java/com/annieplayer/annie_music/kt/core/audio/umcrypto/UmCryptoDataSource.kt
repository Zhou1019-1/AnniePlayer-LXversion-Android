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
    private var plainLength = C.LENGTH_UNSET.toLong()
    private var transferListener: TransferListener? = null

    val decrypted: Boolean get() = handle != null

    override fun open(dataSpec: DataSpec): Long {
        close()
        sourceUri = dataSpec.uri
        val url = dataSpec.uri.toString()
        val probe = UmCryptoSniffer.sniff(url, userAgent)
        descriptor = probe
        val source = upstreamFactory.createDataSource()
        transferListener?.let { source.addTransferListener(it) }
        upstream = source
        val opened = source.open(dataSpec)
        plainPosition = dataSpec.position
        if (probe == null) {
            plainLength = opened
            return opened
        }
        val outcome = UmCrypto.openOrReason(probe, UmCryptoKeys.get(url))
        val crypto = outcome.handle ?: throw IOException(
            UmCryptoFailure.message(
                descriptor = probe,
                hasEkey = !UmCryptoKeys.get(url).isNullOrBlank(),
                nativeAvailable = UmCrypto.available,
                reason = outcome.reason,
            ),
        )
        handle = crypto
        plainLength = if (probe.plainLen >= 0) probe.plainLen else C.LENGTH_UNSET.toLong()
        val requested = dataSpec.length
        val available = remaining()
        return if (requested != C.LENGTH_UNSET.toLong() && available != C.LENGTH_UNSET.toLong()) {
            minOf(requested, available)
        } else if (available != C.LENGTH_UNSET.toLong()) {
            available
        } else {
            requested
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val source = upstream ?: return C.RESULT_END_OF_INPUT
        val left = remaining()
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val want = if (left == C.LENGTH_UNSET.toLong()) length else minOf(length.toLong(), left).toInt()
        val read = source.read(buffer, offset, want)
        if (read <= 0) return read
        handle?.decryptRange(buffer, offset, read, plainPosition)
        plainPosition += read
        return read
    }

    override fun getUri(): Uri? = sourceUri

    override fun close() {
        handle?.close()
        handle = null
        runCatching { upstream?.close() }
        upstream = null
    }

    override fun addTransferListener(transferListener: TransferListener) {
        this.transferListener = transferListener
        upstream?.addTransferListener(transferListener)
    }

    private fun remaining(): Long =
        if (plainLength == C.LENGTH_UNSET.toLong()) {
            C.LENGTH_UNSET.toLong()
        } else {
            (plainLength - plainPosition).coerceAtLeast(0L)
        }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val userAgent: String? = null,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = UmCryptoDataSource(upstreamFactory, userAgent)
    }
}

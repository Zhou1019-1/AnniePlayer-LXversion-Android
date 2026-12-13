package com.annieplayer.annie_music.kt.core.audio.umcrypto

import android.util.Log
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.Closeable

internal interface UmCryptoNative {
    fun probe(head: ByteArray, tail: ByteArray, total: Long): String
    fun open(probeJson: String, ekey: String?): String
    fun decrypt(handle: Long, buffer: ByteArray, offset: Long)
    fun destroy(handle: Long)
    fun formats(): String
}

object UmCrypto {

    private const val TAG = "UmCrypto"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val loaded: Boolean = runCatching { System.loadLibrary("umcrypto") }.isSuccess

    internal val selfTest: UmCryptoNative? = if (loaded) {
        object : UmCryptoNative {
            override fun probe(head: ByteArray, tail: ByteArray, total: Long): String =
                nativeProbe(head, tail, total)

            override fun open(probeJson: String, ekey: String?): String = nativeOpen(probeJson, ekey)

            override fun decrypt(handle: Long, buffer: ByteArray, offset: Long) =
                nativeDecrypt(handle, buffer, offset)

            override fun destroy(handle: Long) = nativeDestroy(handle)

            override fun formats(): String = nativeFormats()
        }
    } else {
        null
    }

    val available: Boolean get() = selfTest != null

    fun supportedFormats(): List<String> {
        val impl = selfTest ?: return emptyList()
        return runCatching { UmCryptoProbe.formatIdsOf(impl.formats()) }.getOrDefault(emptyList())
    }

    internal fun probeJson(head: ByteArray, tail: ByteArray, total: Long): String? {
        val impl = selfTest ?: return null
        return runCatching { impl.probe(head, tail, total) }.getOrNull()
    }

    internal class OpenOutcome(val handle: UmCryptoHandle?, val reason: String?)

    internal fun open(descriptor: UmCryptoDescriptor, ekey: String?): UmCryptoHandle? =
        openOrReason(descriptor, ekey).handle

    internal fun openOrReason(descriptor: UmCryptoDescriptor, ekey: String?): OpenOutcome {
        val impl = selfTest ?: return OpenOutcome(null, "解密组件未加载")
        val raw = runCatching { impl.open(descriptor.rawJson, ekey ?: descriptor.embeddedEkey) }
            .getOrNull() ?: return OpenOutcome(null, "解密组件调用失败")
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return OpenOutcome(null, "解密组件返回了无法解析的结果")
        val handle = obj["handle"]?.jsonPrimitive?.longOrNull
        if (handle == null || handle == 0L) {
            val reason = obj["error"]?.jsonPrimitive?.contentOrNull.orEmpty().ifEmpty { "ekey 无法解析" }
            Log.w(TAG, "open failed: $reason")
            return OpenOutcome(null, reason)
        }
        return OpenOutcome(
            UmCryptoHandle(handle, UmCryptoFormat.of(descriptor.formatId) ?: UmCryptoFormat.Qmc),
            null,
        )
    }

    private external fun nativeProbe(head: ByteArray, tail: ByteArray, total: Long): String

    private external fun nativeOpen(probeJson: String, ekey: String?): String

    private external fun nativeDecrypt(handle: Long, buffer: ByteArray, offset: Long)

    private external fun nativeDestroy(handle: Long)

    private external fun nativeFormats(): String
}

class UmCryptoHandle internal constructor(
    private var pointer: Long,
    val format: UmCryptoFormat,
) : Closeable {

    private var scratch = ByteArray(0)

    val isOpen: Boolean get() = pointer != 0L

    @Synchronized
    fun decrypt(buffer: ByteArray, length: Int, streamOffset: Long) {
        if (pointer == 0L || length <= 0) return
        if (length == buffer.size) {
            UmCrypto.selfTest?.decrypt(pointer, buffer, streamOffset)
            return
        }
        if (scratch.size < length) scratch = ByteArray(length)
        System.arraycopy(buffer, 0, scratch, 0, length)
        UmCrypto.selfTest?.decrypt(pointer, scratch, streamOffset)
        System.arraycopy(scratch, 0, buffer, 0, length)
    }

    @Synchronized
    fun decryptRange(buffer: ByteArray, offset: Int, length: Int, streamOffset: Long) {
        if (pointer == 0L || length <= 0) return
        if (offset == 0 && length == buffer.size) {
            decrypt(buffer, length, streamOffset)
            return
        }
        if (scratch.size < length) scratch = ByteArray(length)
        System.arraycopy(buffer, offset, scratch, 0, length)
        UmCrypto.selfTest?.decrypt(pointer, scratch, streamOffset)
        System.arraycopy(scratch, 0, buffer, offset, length)
    }

    @Synchronized
    override fun close() {
        val current = pointer
        pointer = 0L
        if (current != 0L) runCatching { UmCrypto.selfTest?.destroy(current) }
    }
}

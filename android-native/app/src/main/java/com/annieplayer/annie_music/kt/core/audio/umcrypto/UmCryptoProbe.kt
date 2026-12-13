package com.annieplayer.annie_music.kt.core.audio.umcrypto

import com.annieplayer.annie_music.kt.data.local.stream.StreamTag
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class UmCryptoDescriptor(
    val formatId: String,
    val footerSize: Long,
    val plainLen: Long,
    val embeddedEkey: String?,
    val rawJson: String,
) {
    val format: UmCryptoFormat? get() = UmCryptoFormat.of(formatId)

    val hasEmbeddedKey: Boolean get() = !embeddedEkey.isNullOrBlank()
}

object UmCryptoProbe {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val audioMagics: List<ByteArray> = listOf(
        "fLaC".toByteArray(Charsets.US_ASCII),
        "ID3".toByteArray(Charsets.US_ASCII),
        "OggS".toByteArray(Charsets.US_ASCII),
        "RIFF".toByteArray(Charsets.US_ASCII),
        "FORM".toByteArray(Charsets.US_ASCII),
        "FRM8".toByteArray(Charsets.US_ASCII),
        "MAC ".toByteArray(Charsets.US_ASCII),
        "wvpk".toByteArray(Charsets.US_ASCII),
        "TTA1".toByteArray(Charsets.US_ASCII),
        "MPCK".toByteArray(Charsets.US_ASCII),
        "DSD ".toByteArray(Charsets.US_ASCII),
    )

    fun looksPlain(head: ByteArray): Boolean {
        if (head.size >= 8 && head.copyOfRange(4, 8).contentEquals("ftyp".toByteArray())) return true
        if (head.size >= 2 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0) return true
        return audioMagics.any { magic ->
            head.size >= magic.size && head.copyOfRange(0, magic.size).contentEquals(magic)
        }
    }

    fun plainExtensionOf(head: ByteArray): String? =
        runCatching { StreamTag.extensionOf(head) }.getOrNull()

    fun parse(probeJson: String?, contentLength: Long): UmCryptoDescriptor? {
        if (probeJson.isNullOrBlank()) return null
        val obj = runCatching { json.parseToJsonElement(probeJson).jsonObject }.getOrNull() ?: return null
        if (obj["encrypted"]?.jsonPrimitive?.booleanOrNull == false) return null
        val formatId = obj["format"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val footerSize = obj["footerSize"]?.jsonPrimitive?.longOrNull ?: 0L
        val plainLen = obj["plainLen"]?.jsonPrimitive?.longOrNull
            ?: (contentLength - footerSize).coerceAtLeast(0L)
        val ekey = obj["ekey"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        return UmCryptoDescriptor(formatId, footerSize, plainLen, ekey, probeJson)
    }

    fun formatIdsOf(formatsJson: String): List<String> {
        val obj = runCatching { json.parseToJsonElement(formatsJson).jsonObject }.getOrNull()
            ?: return emptyList()
        return obj["formats"]?.jsonArray
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }
}

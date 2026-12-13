package com.annieplayer.annie_music.kt.data.sources.qq

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object QqAg1 {

    private val Key = byteArrayOf(
        189.toByte(), 48, 95, 16, 208.toByte(), 255.toByte(), 116, 182.toByte(),
        239.toByte(), 84, 218.toByte(), 184.toByte(), 53, 181.toByte(), 225.toByte(), 207.toByte(),
    )

    private val ResponseMask = byteArrayOf(
        122, 63, 140.toByte(), 29, 94, 155.toByte(), 47, 10, 108, 77, 126,
        139.toByte(), 31, 58, 92, 157.toByte(), 14, 43, 111, 74, 129.toByte(),
    )

    private val Part1 = intArrayOf(23, 14, 6, 36, 16, 7, 19)
    private val Part2 = intArrayOf(16, 1, 32, 12, 19, 27, 8, 5)

    private val Scramble = byteArrayOf(
        89, 39, 179.toByte(), 150.toByte(), 218.toByte(), 82, 58, 252.toByte(),
        177.toByte(), 52, 186.toByte(), 123, 120, 64, 242.toByte(), 133.toByte(),
        143.toByte(), 161.toByte(), 121, 179.toByte(),
    )

    private const val Alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val Hex = "0123456789ABCDEF"

    private val random = SecureRandom()

    fun zzcSign(payload: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(payload)
        val hex = StringBuilder(40)
        for (b in digest) {
            hex.append(Hex[(b.toInt() shr 4) and 0xF])
            hex.append(Hex[b.toInt() and 0xF])
        }
        val part1 = buildString(Part1.size) { for (i in Part1) append(hex[i]) }
        val part2 = buildString(Part2.size) { for (i in Part2) append(hex[i]) }
        val mixed = ByteArray(20) { (Scramble[it].toInt() xor digest[it].toInt()).toByte() }
        val tail = b64Encode(mixed).filter { it != '\\' && it != '/' && it != '+' && it != '=' }
        return ("zzc" + part1 + tail + part2).lowercase()
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val nonce = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(Key, "AES"), GCMParameterSpec(128, nonce))
        val sealed = cipher.doFinal(plain)
        val combined = ByteArray(12 + sealed.size)
        System.arraycopy(nonce, 0, combined, 0, 12)
        System.arraycopy(sealed, 0, combined, 12, sealed.size)
        return b64Encode(combined).toByteArray(Charsets.US_ASCII)
    }

    fun decrypt(body: ByteArray): ByteArray =
        ByteArray(body.size) { i ->
            (body[i].toInt() xor ResponseMask[i % ResponseMask.size].toInt()).toByte()
        }

    private fun b64Encode(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i + 2 < bytes.size) {
            val n = ((bytes[i].toInt() and 0xFF) shl 16) or
                ((bytes[i + 1].toInt() and 0xFF) shl 8) or
                (bytes[i + 2].toInt() and 0xFF)
            out.append(Alphabet[(n shr 18) and 0x3F])
            out.append(Alphabet[(n shr 12) and 0x3F])
            out.append(Alphabet[(n shr 6) and 0x3F])
            out.append(Alphabet[n and 0x3F])
            i += 3
        }
        when (bytes.size - i) {
            1 -> {
                val n = (bytes[i].toInt() and 0xFF) shl 16
                out.append(Alphabet[(n shr 18) and 0x3F])
                out.append(Alphabet[(n shr 12) and 0x3F])
                out.append("==")
            }
            2 -> {
                val n = ((bytes[i].toInt() and 0xFF) shl 16) or
                    ((bytes[i + 1].toInt() and 0xFF) shl 8)
                out.append(Alphabet[(n shr 18) and 0x3F])
                out.append(Alphabet[(n shr 12) and 0x3F])
                out.append(Alphabet[(n shr 6) and 0x3F])
                out.append("=")
            }
        }
        return out.toString()
    }
}

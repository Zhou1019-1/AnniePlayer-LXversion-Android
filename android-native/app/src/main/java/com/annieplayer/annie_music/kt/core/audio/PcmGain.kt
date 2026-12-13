package com.annieplayer.annie_music.kt.core.audio

import androidx.media3.common.C
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal object PcmGain {

    fun sampleBytes(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    fun scale(data: ByteArray, offset: Int, length: Int, encoding: Int, gain: Float) {
        if (gain >= 1f || gain < 0f) return
        val step = sampleBytes(encoding)
        if (step == 0) return
        val end = offset + length - (length % step)
        var i = offset
        while (i < end) {
            when (encoding) {
                C.ENCODING_PCM_8BIT -> {
                    val v = (data[i].toInt() and 0xFF) - 128
                    val s = (v * gain).roundToInt().coerceIn(-128, 127) + 128
                    data[i] = s.toByte()
                }

                C.ENCODING_PCM_16BIT -> {
                    val v = ((data[i].toInt() and 0xFF) or (data[i + 1].toInt() shl 8)).toShort().toInt()
                    val s = (v * gain).roundToInt().coerceIn(-32768, 32767)
                    data[i] = s.toByte()
                    data[i + 1] = (s shr 8).toByte()
                }

                C.ENCODING_PCM_24BIT -> {
                    var v = (data[i].toInt() and 0xFF) or
                        ((data[i + 1].toInt() and 0xFF) shl 8) or
                        ((data[i + 2].toInt() and 0xFF) shl 16)
                    if (v and 0x800000 != 0) v = v or -0x1000000
                    val s = (v * gain).roundToInt().coerceIn(-8388608, 8388607)
                    data[i] = s.toByte()
                    data[i + 1] = (s shr 8).toByte()
                    data[i + 2] = (s shr 16).toByte()
                }

                C.ENCODING_PCM_32BIT -> {
                    val raw = (data[i].toInt() and 0xFF) or
                        ((data[i + 1].toInt() and 0xFF) shl 8) or
                        ((data[i + 2].toInt() and 0xFF) shl 16) or
                        (data[i + 3].toInt() shl 24)
                    val s = (raw.toDouble() * gain).roundToLong()
                        .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                    data[i] = s.toByte()
                    data[i + 1] = (s shr 8).toByte()
                    data[i + 2] = (s shr 16).toByte()
                    data[i + 3] = (s shr 24).toByte()
                }

                C.ENCODING_PCM_FLOAT -> {
                    val bits = (data[i].toInt() and 0xFF) or
                        ((data[i + 1].toInt() and 0xFF) shl 8) or
                        ((data[i + 2].toInt() and 0xFF) shl 16) or
                        (data[i + 3].toInt() shl 24)
                    val s = Float.fromBits(bits) * gain
                    val b = s.toRawBits()
                    data[i] = b.toByte()
                    data[i + 1] = (b shr 8).toByte()
                    data[i + 2] = (b shr 16).toByte()
                    data[i + 3] = (b shr 24).toByte()
                }
            }
            i += step
        }
    }
}

package com.annieplayer.annie_music.kt.core.audio.dsd

object DsdUnpack {

    enum class Packing {
        PCM,
        NATIVE_BE,
        NATIVE_LE,
        DOP,
    }

    const val BYTES_PER_WORD = 4

    const val BYTES_PER_PAIR = 8

    const val DSD_BYTES_PER_FRAME = 2

    const val BYTES_PER_FRAME = 6

    fun unpackNativeWords(
        packed: ByteArray,
        packedOffset: Int,
        words: Int,
        out: ByteArray,
        outOffset: Int,
        bigEndian: Boolean,
    ): Int {
        val needIn = words * BYTES_PER_PAIR
        val needOut = words * BYTES_PER_WORD * 2
        if (words <= 0 || packedOffset + needIn > packed.size || outOffset + needOut > out.size) return -1
        var si = packedOffset
        var oi = outOffset
        for (w in 0 until words) {
            if (bigEndian) {
                out[oi] = packed[si]
                out[oi + 1] = packed[si + 4]
                out[oi + 2] = packed[si + 1]
                out[oi + 3] = packed[si + 5]
                out[oi + 4] = packed[si + 2]
                out[oi + 5] = packed[si + 6]
                out[oi + 6] = packed[si + 3]
                out[oi + 7] = packed[si + 7]
            } else {
                out[oi] = packed[si + 3]
                out[oi + 1] = packed[si + 7]
                out[oi + 2] = packed[si + 2]
                out[oi + 3] = packed[si + 6]
                out[oi + 4] = packed[si + 1]
                out[oi + 5] = packed[si + 5]
                out[oi + 6] = packed[si]
                out[oi + 7] = packed[si + 4]
            }
            si += BYTES_PER_PAIR
            oi += BYTES_PER_WORD * 2
        }
        return needOut
    }

    fun unpackDopFrames(
        packed: ByteArray,
        packedOffset: Int,
        frames: Int,
        out: ByteArray,
        outOffset: Int,
    ): Int {
        val needIn = frames * BYTES_PER_FRAME
        val needOut = frames * DSD_BYTES_PER_FRAME * 2
        if (frames <= 0 || packedOffset + needIn > packed.size || outOffset + needOut > out.size) return -1
        var si = packedOffset
        var oi = outOffset
        for (n in 0 until frames) {
            out[oi] = packed[si + 1]
            out[oi + 1] = packed[si + 4]
            out[oi + 2] = packed[si]
            out[oi + 3] = packed[si + 3]
            si += BYTES_PER_FRAME
            oi += DSD_BYTES_PER_FRAME * 2
        }
        return needOut
    }
}

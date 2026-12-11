package com.annieplayer.annie_music.kt.core.audio.dsd

object DsdUnpack {

    enum class Packing {
        PCM,
        NATIVE_BE,
        NATIVE_LE,
        DOP,
        DOP_PADDED,
    }

    const val BYTES_PER_WORD = 4

    const val BYTES_PER_PAIR = 8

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

    const val DOP_FRAME_IN = 6

    const val DOP_FRAME_OUT = 8

    fun padDopFrames(
        packed: ByteArray,
        packedOffset: Int,
        frames: Int,
        out: ByteArray,
        outOffset: Int,
    ): Int {
        val needIn = frames * DOP_FRAME_IN
        val needOut = frames * DOP_FRAME_OUT
        if (frames <= 0 || packedOffset + needIn > packed.size || outOffset + needOut > out.size) return -1
        var si = packedOffset
        var oi = outOffset
        for (n in 0 until frames) {
            out[oi] = 0
            out[oi + 1] = packed[si]
            out[oi + 2] = packed[si + 1]
            out[oi + 3] = packed[si + 2]
            out[oi + 4] = 0
            out[oi + 5] = packed[si + 3]
            out[oi + 6] = packed[si + 4]
            out[oi + 7] = packed[si + 5]
            si += DOP_FRAME_IN
            oi += DOP_FRAME_OUT
        }
        return needOut
    }
}

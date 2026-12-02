package com.annieplayer.annie_music.kt.core.audio.dsd

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class DsdUnpackTest {

    private fun source(bytes: Int): ByteArray = ByteArray(bytes) { (it * 37 + 11).toByte() }

    @Test
    fun native_big_endian_round_trips() {
        val words = 64
        val raw = source(words * 8)
        val packed = ByteArray(words * 8)
        assertEquals(words * 8, NativeDsdPacker.pack(raw, 0, words, packed, 0, true))

        val back = ByteArray(raw.size)
        assertEquals(raw.size, DsdUnpack.unpackNativeWords(packed, 0, words, back, 0, true))
        assertArrayEquals(raw, back)
    }

    @Test
    fun native_little_endian_round_trips() {
        val words = 64
        val raw = source(words * 8)
        val packed = ByteArray(words * 8)
        assertEquals(words * 8, NativeDsdPacker.pack(raw, 0, words, packed, 0, false))

        val back = ByteArray(raw.size)
        assertEquals(raw.size, DsdUnpack.unpackNativeWords(packed, 0, words, back, 0, false))
        assertArrayEquals(raw, back)
    }

    @Test
    fun dop_round_trips_and_drops_markers() {
        val frames = 48
        val raw = source(frames * 4)
        val packed = ByteArray(frames * DopPacker.BYTES_PER_FRAME)
        assertEquals(frames * DopPacker.BYTES_PER_FRAME, DopPacker.pack(raw, 0, frames, packed, 0, false))

        for (frame in 0 until frames) {
            val base = frame * DopPacker.BYTES_PER_FRAME
            val marker = packed[base + 2].toInt() and 0xFF
            assertEquals(packed[base + 5].toInt() and 0xFF, marker)
            assertTrueMarker(marker)
        }

        val back = ByteArray(raw.size)
        assertEquals(raw.size, DsdUnpack.unpackDopFrames(packed, 0, frames, back, 0))
        assertArrayEquals(raw, back)
    }

    private fun assertTrueMarker(marker: Int) {
        if (marker != DopPacker.MARKER_A && marker != DopPacker.MARKER_B) {
            throw AssertionError("unexpected marker " + marker)
        }
    }

    @Test
    fun short_buffers_are_refused() {
        val raw = source(64)
        val packed = ByteArray(64)
        assertEquals(-1, DsdUnpack.unpackNativeWords(packed, 0, 16, raw, 0, true))
        assertEquals(-1, DsdUnpack.unpackDopFrames(packed, 0, 16, ByteArray(4), 0))
    }
}

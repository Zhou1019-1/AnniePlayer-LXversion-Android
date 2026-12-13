package com.annieplayer.annie_music.kt.core.audio.ffmpeg

import com.annieplayer.annie_music.kt.data.model.AudioInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceFormatInfoTest {

    private fun flacInit(bitDepth: Int): ByteArray {
        val out = ByteArray(42)
        out[0] = 'f'.code.toByte()
        out[1] = 'L'.code.toByte()
        out[2] = 'a'.code.toByte()
        out[3] = 'C'.code.toByte()
        out[4] = 0x80.toByte()
        out[5] = 0
        out[6] = 0
        out[7] = 34
        val packed = bitDepth - 1
        out[8 + 12] = ((packed shr 4) and 0x01).toByte()
        out[8 + 13] = ((packed and 0x0F) shl 4).toByte()
        return out
    }

    private fun alacInit(bitDepth: Int): ByteArray {
        val out = ByteArray(24)
        out[5] = bitDepth.toByte()
        return out
    }

    @Test
    fun flac_depth_comes_from_streaminfo() {
        assertEquals(16, flacBitDepthOf(flacInit(16)))
        assertEquals(24, flacBitDepthOf(flacInit(24)))
        assertEquals(32, flacBitDepthOf(flacInit(32)))
    }

    @Test
    fun alac_depth_comes_from_cookie() {
        assertEquals(16, alacBitDepthOf(alacInit(16)))
        assertEquals(24, alacBitDepthOf(alacInit(24)))
    }

    @Test
    fun missing_initialization_data_is_zero() {
        assertEquals(0, flacBitDepthOf(null))
        assertEquals(0, alacBitDepthOf(null))
        assertEquals(0, flacBitDepthOf(ByteArray(10)))
        assertEquals(0, alacBitDepthOf(ByteArray(10)))
    }

    @Test
    fun lossless_streams_report_codec_rate_and_depth() {
        val info = sourceAudioInfo("audio/flac", 96_000, -1, flacInit(24))
        assertEquals("FLAC", info.codec)
        assertEquals(24, info.bitDepth)
        assertEquals(96_000, info.sampleRate)
        assertEquals(0, info.bitrate)
    }

    @Test
    fun lossy_streams_report_no_depth_and_keep_bitrate() {
        val info = sourceAudioInfo("audio/mpeg", 44_100, 320_000, null)
        assertEquals("MP3", info.codec)
        assertEquals(0, info.bitDepth)
        assertEquals(320_000, info.bitrate)
    }

    @Test
    fun mime_labels_match_the_probe_spelling() {
        assertEquals("FLAC", codecLabelOfMime("audio/flac"))
        assertEquals("ALAC", codecLabelOfMime("audio/alac"))
        assertEquals("AAC", codecLabelOfMime("audio/mp4a-latm"))
        assertEquals("MP3", codecLabelOfMime("audio/mpeg"))
        assertEquals("EAC3", codecLabelOfMime("audio/eac3-joc"))
        assertEquals("OPUS", codecLabelOfMime("audio/opus"))
        assertEquals("PCM", codecLabelOfMime("audio/raw"))
        assertEquals("", codecLabelOfMime(null))
    }

    @Test
    fun in_band_depth_wins_over_probe_depth() {
        val inBand = AudioInfo(codec = "FLAC", bitDepth = 24, sampleRate = 96_000)
        val probed = AudioInfo(codec = "FLAC", bitDepth = 16, sampleRate = 96_000, bitrate = 2_300_000)
        val merged = fillMissingAudioInfo(inBand, probed)
        assertEquals(24, merged.bitDepth)
        assertEquals(2_300_000, merged.bitrate)
    }

    @Test
    fun weaker_later_source_cannot_lower_known_values() {
        val probed = AudioInfo(codec = "FLAC", bitDepth = 16, sampleRate = 96_000, bitrate = 2_300_000)
        val merged = fillMissingAudioInfo(probed, AudioInfo(codec = "FLAC", sampleRate = 96_000))
        assertEquals(16, merged.bitDepth)
        assertEquals(2_300_000, merged.bitrate)
    }

    @Test
    fun empty_base_takes_everything_from_extra() {
        val probed = AudioInfo(codec = "FLAC", bitDepth = 16, sampleRate = 44_100)
        assertEquals(probed, fillMissingAudioInfo(AudioInfo(), probed))
        assertEquals(probed, fillMissingAudioInfo(null, probed))
    }

    @Test
    fun null_extra_keeps_base() {
        val base = AudioInfo(codec = "FLAC", sampleRate = 44_100)
        assertEquals(base, fillMissingAudioInfo(base, null))
    }

    @Test
    fun both_null_is_empty() {
        assertTrue(fillMissingAudioInfo(null, null).isEmpty)
    }

    @Test
    fun replay_gain_survives_either_order() {
        val withGain = AudioInfo(codec = "FLAC", sampleRate = 44_100, replayGainDb = -3.5f)
        val plain = AudioInfo(codec = "FLAC", sampleRate = 44_100)
        assertEquals(-3.5f, fillMissingAudioInfo(withGain, plain).replayGainDb, 0f)
        assertEquals(-3.5f, fillMissingAudioInfo(plain, withGain).replayGainDb, 0f)
    }
}

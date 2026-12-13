package com.annieplayer.annie_music.kt.core.audio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SamePcmSpecTest {

    private fun format(
        rate: Int = 44_100,
        channels: Int = 2,
        encoding: Int = C.ENCODING_PCM_16BIT,
        id: String? = null,
    ): Format = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setSampleRate(rate)
        .setChannelCount(channels)
        .setPcmEncoding(encoding)
        .setId(id)
        .build()

    @Test
    fun `同规格不同曲目要认成同一份`() {
        assertTrue(samePcmSpec(format(id = "track-a"), format(id = "track-b")))
    }

    @Test
    fun `规格任一字段不同就不是同一份`() {
        val base = format()
        assertFalse(samePcmSpec(base, format(rate = 48_000)))
        assertFalse(samePcmSpec(base, format(channels = 1)))
        assertFalse(samePcmSpec(base, format(encoding = C.ENCODING_PCM_24BIT)))
        assertFalse(samePcmSpec(base, format().buildUpon().setSampleMimeType(MimeTypes.AUDIO_FLAC).build()))
    }

    @Test
    fun `没有上一次格式时不复用`() {
        assertFalse(samePcmSpec(null, format()))
    }
}

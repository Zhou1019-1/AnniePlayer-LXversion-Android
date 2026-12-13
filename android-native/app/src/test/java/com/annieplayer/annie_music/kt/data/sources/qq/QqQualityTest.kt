package com.annieplayer.annie_music.kt.data.sources.qq

import com.annieplayer.annie_music.kt.data.model.Quality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QqQualityTest {

    private fun song(file: Map<String, Any?>?): Map<String, Any?> =
        if (file == null) emptyMap() else mapOf("file" to file)

    private val superLadyFile: Map<String, Any?> = mapOf(
        "media_mid" to "0035DsZH0uX4PE",
        "size_128mp3" to 2436080L,
        "size_320mp3" to 0L,
        "size_flac" to 0L,
        "size_hires" to 0L,
        "size_new" to listOf(
            112938592L, 0L, 0L, 6707583L, 0L, 14126255L, 0L, 1446587L,
            34487752L, 0L, 8548744L, 28573214L, 15826706L, 0L, 0L, 0L,
        ),
    )

    private val noFlacFile: Map<String, Any?> = mapOf(
        "size_128mp3" to 3413690L,
        "size_320mp3" to 0L,
        "size_flac" to 0L,
        "size_hires" to 0L,
        "size_new" to List(16) { 0L },
    )

    private val hiresFile: Map<String, Any?> = mapOf(
        "size_128mp3" to 2436080L,
        "size_320mp3" to 0L,
        "size_flac" to 0L,
        "size_hires" to 123456789L,
        "size_new" to listOf(
            0L, 0L, 0L, 6707583L, 0L, 0L, 0L, 0L,
            34487752L, 0L, 0L, 0L, 0L, 0L, 0L, 0L,
        ),
    )

    @Test
    fun size_new_slot_eight_marks_flac() {
        assertEquals(
            listOf(Quality.flac, Quality.k320k, Quality.k128k),
            qqQualities(song(superLadyFile)),
        )
    }

    @Test
    fun size_new_slot_one_is_not_flac() {
        val file = superLadyFile.toMutableMap()
        file["size_new"] = listOf(
            112938592L, 35537043L, 0L, 6707583L, 0L, 14126255L, 0L, 1446587L,
            0L, 0L, 8548744L, 28573214L, 15826706L, 0L, 0L, 0L,
        )
        assertEquals(
            listOf(Quality.k320k, Quality.k128k),
            qqQualities(song(file)),
        )
    }

    @Test
    fun size_hires_marks_hires_above_flac() {
        assertEquals(
            listOf(Quality.hires, Quality.flac, Quality.k320k, Quality.k128k),
            qqQualities(song(hiresFile)),
        )
    }

    @Test
    fun flat_top_level_fields_still_win() {
        val s: Map<String, Any?> = mapOf(
            "sizeflac" to 31000000L,
            "size320" to 10000000L,
            "size128" to 4000000L,
        )
        assertEquals(
            listOf(Quality.flac, Quality.k320k, Quality.k128k),
            qqQualities(s),
        )
    }

    @Test
    fun no_size_fields_falls_back_to_128k() {
        assertEquals(listOf(Quality.k128k), qqQualities(emptyMap()))
        assertEquals(listOf(Quality.k128k), qqQualities(song(null)))
    }

    @Test
    fun only_128k_when_every_slot_is_zero() {
        assertEquals(listOf(Quality.k128k), qqQualities(song(noFlacFile)))
    }

    @Test
    fun quality_sizes_come_from_size_new() {
        val sizes = qqQualitySizes(song(superLadyFile))
        assertEquals(34487752L, sizes[Quality.flac] ?: -1L)
        assertEquals(6707583L, sizes[Quality.k320k] ?: -1L)
        assertEquals(2436080L, sizes[Quality.k128k] ?: -1L)
        assertNull(sizes[Quality.hires])
    }

    @Test
    fun quality_sizes_prefer_named_hires() {
        val sizes = qqQualitySizes(song(hiresFile))
        assertEquals(123456789L, sizes[Quality.hires] ?: -1L)
        assertEquals(34487752L, sizes[Quality.flac] ?: -1L)
    }

    @Test
    fun map_qq_song_keeps_flac_from_real_search_item() {
        val s: Map<String, Any?> = mapOf(
            "mid" to "0035DsZH0uX4PE",
            "name" to "Super Lady",
            "interval" to 152,
            "singer" to listOf(mapOf("mid" to "003hcAVs1IB7c8", "name" to "i-dle", "type" to 2)),
            "album" to mapOf("mid" to "001lUW6F2Qdb6b", "name" to "2"),
            "file" to superLadyFile,
        )
        val mapped = mapQQSong(s)
        assertEquals(
            listOf(Quality.flac, Quality.k320k, Quality.k128k),
            mapped.qualities,
        )
        assertEquals(34487752L, mapped.qualitySizes[Quality.flac] ?: -1L)
    }

    @Test
    fun quality_sizes_skip_zero_slots() {
        val sizes = qqQualitySizes(song(noFlacFile))
        assertNull(sizes[Quality.hires])
        assertNull(sizes[Quality.flac])
        assertNull(sizes[Quality.k320k])
        assertEquals(3413690L, sizes[Quality.k128k] ?: -1L)
    }
}

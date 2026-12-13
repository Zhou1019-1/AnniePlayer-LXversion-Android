package com.annieplayer.annie_music.kt.data.sources.netease

import org.junit.Assert.assertEquals
import org.junit.Test

class NeteasePlaylistRequestTest {

    @Test
    fun id_beyond_int32_is_kept_verbatim() {
        val out = neteaseTrackIdRequests(listOf(mapOf("id" to 3434798390L, "v" to 4)))
        assertEquals(1, out.size)
        assertEquals(3434798390L, out[0]["id"])
    }

    @Test
    fun id_within_int32_keeps_its_value() {
        val out = neteaseTrackIdRequests(listOf(mapOf("id" to 3138416, "v" to 12)))
        assertEquals(3138416L, out[0]["id"])
    }

    @Test
    fun missing_id_becomes_zero() {
        val out = neteaseTrackIdRequests(listOf(mapOf("v" to 1)))
        assertEquals(0L, out[0]["id"])
    }

    @Test
    fun v_is_kept_as_int() {
        val out = neteaseTrackIdRequests(listOf(mapOf("id" to 3434798390L, "v" to 4)))
        assertEquals(4, out[0]["v"])
    }

    @Test
    fun every_id_survives_the_round_trip() {
        val ids = listOf(3434798390L, 2683699962L, 1839931917L, 3138416L, 4294967296L)
        val out = neteaseTrackIdRequests(ids.map { mapOf("id" to it, "v" to 0) })
        assertEquals(ids, out.map { it["id"] })
    }

    @Test
    fun order_is_preserved() {
        val ids = listOf(9L, 3L, 7L)
        val out = neteaseTrackIdRequests(ids.map { mapOf("id" to it, "v" to 0) })
        assertEquals(ids, out.map { it["id"] })
    }
}

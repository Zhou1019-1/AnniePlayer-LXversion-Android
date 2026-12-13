package com.annieplayer.annie_music.kt.data.sources.qq

import org.junit.Assert.assertEquals
import org.junit.Test

class QqSearchParamsTest {

    @Test
    fun song_search_defaults_to_type_seven() {
        val p = qqSearchParams("晴天", 60, 1)
        assertEquals(7, p["search_type"])
    }

    @Test
    fun album_and_singer_keep_their_codes() {
        assertEquals(2, qqSearchParams("晴天", 30, 1, QQ_SEARCH_TYPE_ALBUM)["search_type"])
        assertEquals(1, qqSearchParams("晴天", 30, 1, QQ_SEARCH_TYPE_SINGER)["search_type"])
    }

    @Test
    fun tier_codes_are_the_inverted_ones() {
        assertEquals(7, QQ_SEARCH_TYPE_SONG)
        assertEquals(1, QQ_SEARCH_TYPE_SINGER)
        assertEquals(2, QQ_SEARCH_TYPE_ALBUM)
    }

    @Test
    fun grp_is_a_string_one() {
        val p = qqSearchParams("晴天", 60, 1)
        assertEquals("1", p["grp"])
    }

    @Test
    fun paging_and_size_pass_through() {
        val p = qqSearchParams("晴天", 60, 3)
        assertEquals(3, p["page_num"])
        assertEquals(60, p["num_per_page"])
        assertEquals("晴天", p["query"])
    }

    @Test
    fun param_set_is_exactly_the_five_keys() {
        val p = qqSearchParams("晴天", 60, 1)
        assertEquals(
            listOf("query", "search_type", "num_per_page", "page_num", "grp"),
            p.keys.toList(),
        )
    }
}

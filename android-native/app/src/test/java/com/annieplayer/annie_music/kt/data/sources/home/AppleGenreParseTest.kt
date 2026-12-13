package com.annieplayer.annie_music.kt.data.sources.home

import com.annieplayer.annie_music.kt.data.model.HomeTarget
import com.annieplayer.annie_music.kt.data.model.MusicPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleGenreParseTest {

    @Test
    fun cards_keep_api_order_and_short_name() {
        val raw = recommendation(
            listOf(
                curator("1019400042", "Apple Music 国语流行", "国语流行", "e46689"),
                curator("1019399551", "Apple Music K-Pop", "K-Pop", "e46689"),
            ),
        )
        val cards = parseAppleGenreCards(raw)
        assertEquals(listOf("国语流行", "K-Pop"), cards.map { it.title })
        assertEquals(listOf("1019400042", "1019399551"), cards.map { it.id })
    }

    @Test
    fun card_falls_back_to_full_name_when_short_name_missing() {
        val raw = recommendation(
            listOf(
                mapOf(
                    "id" to "976439534",
                    "type" to "apple-curators",
                    "attributes" to mapOf(
                        "name" to "Apple Music 乡村音乐",
                        "artwork" to mapOf("url" to "https://example.com/a/{w}x{h}bb.jpg"),
                    ),
                ),
            ),
        )
        assertEquals("Apple Music 乡村音乐", parseAppleGenreCards(raw).single().title)
    }

    @Test
    fun card_uses_subscription_hero_and_falls_back_to_artwork() {
        val raw = recommendation(
            listOf(
                curator("1", "Apple Music 摇滚", "摇滚", "e46689"),
                mapOf(
                    "id" to "2",
                    "type" to "apple-curators",
                    "attributes" to mapOf(
                        "shortName" to "爵士",
                        "artwork" to mapOf("url" to "https://example.com/j/{w}x{h}bb.jpg"),
                    ),
                ),
            ),
        )
        val cards = parseAppleGenreCards(raw)
        assertEquals("https://example.com/h1/1440x810sr.jpg", cards[0].hero)
        assertEquals("https://example.com/a1/1200x1200bb.jpg", cards[0].cover)
        assertEquals("https://example.com/j/1200x1200bb.jpg", cards[1].hero)
    }

    @Test
    fun non_curator_entities_are_dropped() {
        val raw = recommendation(
            listOf(
                mapOf("id" to "ed1", "type" to "editorial-items", "attributes" to mapOf("name" to "编辑精选")),
                curator("1019400042", "Apple Music 国语流行", "国语流行", "e46689"),
            ),
        )
        val cards = parseAppleGenreCards(raw)
        assertEquals(1, cards.size)
        assertEquals("国语流行", cards.single().title)
    }

    @Test
    fun empty_recommendation_returns_nothing() {
        assertTrue(parseAppleGenreCards(emptyMap()).isEmpty())
        assertTrue(parseAppleGenreCards(mapOf("data" to emptyList<Any?>())).isEmpty())
        assertTrue(
            parseAppleGenreCards(
                mapOf("data" to listOf(mapOf("relationships" to mapOf("contents" to mapOf("data" to emptyList<Any?>()))))),
            ).isEmpty(),
        )
    }

    @Test
    fun detail_maps_curator_header_and_sections() {
        val raw = detail(
            id = "1019399551",
            name = "Apple Music K-Pop",
            shortName = "K-Pop",
            note = "“偶像”浪潮恒久不衰",
            sections = listOf(
                section(id = "hero", kind = 316, children = listOf(heroChild("h1", playlist("pl.a", "KPOPWRLD")))),
                section(id = "playlists", kind = 326, name = "歌单", contents = listOf(playlist("pl.b", "K-Pop 精选")), roomId = "6578423464"),
                section(id = "artists", kind = 326, name = "我们喜欢的艺人", contents = listOf(artist("1831651635", "CORTIS")), roomId = "6578423472"),
            ),
        )
        val detail = parseAppleGenreDetail(raw)!!
        assertEquals("1019399551", detail.id)
        assertEquals("K-Pop", detail.title)
        assertEquals("“偶像”浪潮恒久不衰", detail.note)
        assertEquals("https://example.com/h1/1440x923sr.jpg", detail.hero)
        assertEquals("https://example.com/a1/1200x1200bb.jpg", detail.cover)
        assertEquals(listOf("hero", "playlists", "artists"), detail.sections.map { it.id })
        assertEquals(NewTabSectionKind.Hero, detail.sections[0].kind)
        assertEquals(NewTabSectionKind.Cards, detail.sections[1].kind)
        assertEquals("6578423464", detail.sections[1].roomId)
        assertEquals(NewTabSectionKind.Cards, detail.sections[2].kind)
        assertEquals("6578423472", detail.sections[2].roomId)
        val target = detail.sections[2].items.single().target
        assertTrue(target is HomeTarget.Artist)
        assertEquals("1831651635", (target as HomeTarget.Artist).id)
        assertEquals(MusicPlatform.apple, target.platform)
    }

    @Test
    fun detail_without_grouping_keeps_header_only() {
        val raw = detail(
            id = "1019400042",
            name = "Apple Music 国语流行",
            shortName = "国语流行",
            note = "历经岁月温养",
            sections = emptyList(),
            grouped = false,
        )
        val detail = parseAppleGenreDetail(raw)!!
        assertEquals("国语流行", detail.title)
        assertTrue(detail.sections.isEmpty())
    }

    @Test
    fun detail_without_id_returns_null() {
        assertNull(parseAppleGenreDetail(emptyMap()))
        assertNull(parseAppleGenreDetail(mapOf("data" to listOf(mapOf("type" to "apple-curators")))))
    }

    @Test
    fun cards_merge_every_recommendation_block() {
        val raw = mapOf(
            "data" to listOf(
                mapOf(
                    "id" to "15-5eVOoBrWhapP5ex1h5VAhb",
                    "type" to "personal-recommendation",
                    "attributes" to mapOf("title" to mapOf("stringForDisplay" to "カテゴリを検索")),
                    "relationships" to mapOf("contents" to mapOf("data" to emptyList<Any?>())),
                ),
                mapOf(
                    "id" to "15-QPubff1GV42bXIzS4semD",
                    "type" to "personal-recommendation",
                    "attributes" to mapOf("title" to mapOf("stringForDisplay" to "")),
                    "relationships" to mapOf(
                        "contents" to mapOf(
                            "data" to listOf(
                                curator("1019399547", "Apple Music J-Pop", "J-Pop", "e46689"),
                                curator("976439536", "Apple Music エレクトロニック", "エレクトロニック", "6b8ce9"),
                            ),
                        ),
                    ),
                ),
            ),
        )
        assertEquals(
            listOf("J-Pop", "エレクトロニック"),
            parseAppleGenreCards(raw).map { it.title },
        )
    }

    @Test
    fun cards_dedup_across_recommendation_blocks() {
        val same = curator("1019400042", "Apple Music 国语流行", "国语流行", "e46689")
        val raw = mapOf(
            "data" to listOf(
                mapOf("id" to "a", "relationships" to mapOf("contents" to mapOf("data" to listOf(same)))),
                mapOf("id" to "b", "relationships" to mapOf("contents" to mapOf("data" to listOf(same)))),
            ),
        )
        assertEquals(1, parseAppleGenreCards(raw).size)
    }

    private fun recommendation(contents: List<Any?>): Map<String, Any?> = mapOf(
        "data" to listOf(
            mapOf(
                "id" to "15-1rftDcJrVqXFvoxKhuVG4",
                "type" to "personal-recommendation",
                "attributes" to mapOf("title" to mapOf("stringForDisplay" to "类别浏览")),
                "relationships" to mapOf("contents" to mapOf("data" to contents)),
            ),
        ),
    )

    private fun curator(id: String, name: String, shortName: String, bgColor: String): Map<String, Any?> = mapOf(
        "id" to id,
        "type" to "apple-curators",
        "attributes" to mapOf(
            "name" to name,
            "shortName" to shortName,
            "artwork" to mapOf(
                "url" to "https://example.com/a$id/{w}x{h}bb.jpg",
                "bgColor" to bgColor,
            ),
            "editorialArtwork" to mapOf(
                "subscriptionHero" to mapOf(
                    "url" to "https://example.com/h$id/{w}x{h}sr.jpg",
                    "width" to 4320,
                    "height" to 1080,
                    "bgColor" to bgColor,
                ),
            ),
            "editorialNotes" to mapOf("short" to "简介", "standard" to "长简介"),
        ),
    )

    private fun detail(
        id: String,
        name: String,
        shortName: String,
        note: String,
        sections: List<Any?>,
        grouped: Boolean = true,
    ): Map<String, Any?> {
        val attributes = mapOf(
            "name" to name,
            "shortName" to shortName,
            "artwork" to mapOf("url" to "https://example.com/a1/{w}x{h}bb.jpg"),
            "editorialArtwork" to mapOf(
                "subscriptionHero" to mapOf("url" to "https://example.com/h1/{w}x{h}sr.jpg"),
            ),
            "editorialNotes" to mapOf("short" to note),
        )
        val relationships = if (grouped) {
            mapOf(
                "grouping" to mapOf(
                    "data" to listOf(
                        mapOf(
                            "id" to "170725",
                            "type" to "groupings",
                            "attributes" to mapOf("name" to shortName),
                            "relationships" to mapOf(
                                "tabs" to mapOf(
                                    "data" to listOf(
                                        mapOf(
                                            "id" to "default",
                                            "type" to "editorial-elements",
                                            "relationships" to mapOf(
                                                "children" to mapOf("data" to sections),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            )
        } else {
            mapOf("grouping" to mapOf("href" to "/v1/catalog/cn/apple-curators/$id/grouping"))
        }
        return mapOf(
            "data" to listOf(
                mapOf(
                    "id" to id,
                    "type" to "apple-curators",
                    "attributes" to attributes,
                    "relationships" to relationships,
                ),
            ),
        )
    }

    private fun section(
        id: String,
        kind: Int,
        name: String = "",
        contents: List<Any?>? = null,
        children: List<Any?>? = null,
        roomId: String? = null,
    ): Map<String, Any?> {
        val attributes = buildMap<String, Any?> {
            put("editorialElementKind", kind.toString())
            put("name", name)
            put("displayStyle", "compact")
        }
        val relationships = buildMap<String, Any?> {
            if (contents != null) put("contents", mapOf("data" to contents))
            if (children != null) put("children", mapOf("data" to children))
            if (roomId != null) put("room", mapOf("data" to listOf(mapOf("id" to roomId))))
        }
        return buildMap {
            put("id", id)
            put("attributes", attributes)
            if (relationships.isNotEmpty()) put("relationships", relationships)
        }
    }

    private fun heroChild(id: String, content: Any?): Map<String, Any?> = mapOf(
        "id" to id,
        "type" to "editorial-elements",
        "attributes" to mapOf("editorialElementKind" to "317"),
        "relationships" to mapOf("contents" to mapOf("data" to listOf(content))),
    )

    private fun playlist(id: String, name: String): Map<String, Any?> = mapOf(
        "id" to id,
        "type" to "playlists",
        "attributes" to mapOf(
            "name" to name,
            "curatorName" to "Apple Music",
            "artwork" to mapOf("url" to "https://example.com/$id/{w}x{h}bb.jpg"),
        ),
    )

    private fun artist(id: String, name: String): Map<String, Any?> = mapOf(
        "id" to id,
        "type" to "artists",
        "attributes" to mapOf(
            "name" to name,
            "artwork" to mapOf("url" to "https://example.com/$id/{w}x{h}bb.jpg"),
        ),
    )
}

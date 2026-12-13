package com.annieplayer.annie_music.kt.core.audio.apple

import org.junit.Assert.assertEquals
import org.junit.Test

class AppleHlsKeyTest {

    private val mediaUrl =
        "https://aod.itunes.apple.com/itunes-assets/HLSMusic221/v4/8e/fe/7b/" +
            "8efe7bac-8cc9-de94-633d-677ca769da3b/P1547664244_A1838810951_audio_en_gr2304_alac.m3u8"

    private fun playlist() = parseAppleMediaPlaylist(mediaUrl, ShowgirlAlac)

    @Test
    fun shared_key_segments_keep_the_prefetch_key() {
        val p = playlist()
        assertEquals(SharedKey, p.keyForSegment(0))
        assertEquals(SharedKey, p.keyForSegment(1))
    }

    @Test
    fun track_key_starts_at_third_segment() {
        val p = playlist()
        for (i in 2 until p.segments.size) {
            assertEquals("segment $i", TrackKey, p.keyForSegment(i))
        }
    }

    @Test
    fun resolved_keys_collapse_to_two_templates() {
        val p = playlist()
        val distinct = p.segments.indices.map { p.keyForSegment(it) }.distinct()
        assertEquals(listOf(SharedKey, TrackKey), distinct)
    }

    @Test
    fun byterange_and_duration_are_parsed() {
        val p = playlist()
        assertEquals(16, p.segments.size)
        assertEquals(0L, p.initStart)
        assertEquals(1023L, p.initLength)
        assertEquals(1023L, p.segments[0].rangeStart)
        assertEquals(2786000L, p.segments[0].rangeLength)
        assertEquals(2787023L, p.segments[1].rangeStart)
        assertEquals(3094145L, p.segments[1].rangeLength)
        assertEquals(14.93333, p.segments[0].durationSeconds, 1e-5)
        assertEquals(2.07381, p.segments[15].durationSeconds, 1e-5)
    }

    @Test
    fun playlist_without_any_key_falls_back_to_generic() {
        val p = parseAppleMediaPlaylist(
            "https://example.com/a.m3u8",
            """
            #EXTM3U
            #EXTINF:4,
            a.mp4
            """.trimIndent(),
        )
        assertEquals(GENERIC_SKD, p.keyForSegment(0))
        assertEquals(GENERIC_SKD, p.keyForSegment(7))
    }

    private companion object {
        const val SharedKey = "skd://itunes.apple.com/P000000000/s1/e1"
        const val TrackKey = "skd://itunes.apple.com/p1547664244/c6"

        val ShowgirlAlac = """
            #EXTM3U
            #EXT-X-TARGETDURATION:15
            #EXT-X-VERSION:7
            #EXT-X-MEDIA-SEQUENCE:0
            #EXT-X-PLAYLIST-TYPE:VOD
            #EXT-X-INDEPENDENT-SEGMENTS
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://itunes.apple.com/P000000000/s1/e1",KEYFORMAT="com.apple.streamingkeydelivery",KEYFORMATVERSIONS="1"
            #EXT-X-MAP:URI="P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4",BYTERANGE="1023@0"
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:2786000@1023
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3094145@2787023
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://itunes.apple.com/p1547664244/c6",KEYFORMAT="com.apple.streamingkeydelivery",KEYFORMATVERSIONS="1"
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3195447@5881168
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3449695@9076615
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3545444@12526310
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3351072@16071754
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3176910@19422826
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3349169@22599736
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3477519@25948905
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3573148@29426424
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3397934@32999572
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3100701@36397506
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3566821@39498207
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3592254@43065028
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:14.93333,
            #EXT-X-BYTERANGE:3141388@46657282
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXTINF:2.07381,
            #EXT-X-BYTERANGE:236120@49798670
            P1547664244_A1838810951_audio_en_gr2304_alac_m.mp4
            #EXT-X-ENDLIST
        """.trimIndent()
    }
}

package com.annieplayer.annie_music.kt.features.player

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLandscapeGeometryTest {

    @Test
    fun cover_follows_height_when_width_is_abundant() {
        val geo = playerLandscapeGeometry(availableWidth = 1018.dp, availableHeight = 384.dp)
        assertEquals(384.dp, geo.coverSize)
        assertEquals(20.dp, geo.gap)
        assertFalse(geo.compact)
    }

    @Test
    fun cover_is_capped_for_tall_landscape_windows() {
        val geo = playerLandscapeGeometry(availableWidth = 1600.dp, availableHeight = 700.dp)
        assertEquals(PlayerLandscapeCoverMax, geo.coverSize)
    }

    @Test
    fun cover_follows_width_when_height_is_abundant() {
        val geo = playerLandscapeGeometry(availableWidth = 600.dp, availableHeight = 500.dp)
        assertEquals(264.dp, geo.coverSize)
    }

    @Test
    fun compact_mode_kicks_in_below_threshold() {
        val compact = playerLandscapeGeometry(availableWidth = 800.dp, availableHeight = 220.dp)
        assertTrue(compact.compact)
        assertEquals(12.dp, compact.gap)
        assertEquals(220.dp, compact.coverSize)

        val normal = playerLandscapeGeometry(availableWidth = 800.dp, availableHeight = 300.dp)
        assertFalse(normal.compact)
    }

    @Test
    fun cover_never_collapses_below_floor() {
        val geo = playerLandscapeGeometry(availableWidth = 100.dp, availableHeight = 60.dp)
        assertEquals(96.dp, geo.coverSize)
    }

    @Test
    fun cover_never_exceeds_available_height() {
        val geo = playerLandscapeGeometry(availableWidth = 2000.dp, availableHeight = 420.dp)
        assertTrue(geo.coverSize <= 420.dp)
    }
}

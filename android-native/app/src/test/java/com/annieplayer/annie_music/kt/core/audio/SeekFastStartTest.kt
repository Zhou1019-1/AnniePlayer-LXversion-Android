package com.annieplayer.annie_music.kt.core.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekFastStartTest {

    private var now = 1_000L
    private val window = SeekFastStart(windowMs = 5_000L, clock = { now })

    @Test
    fun `没 seek 过就不生效`() {
        assertFalse(window.active())
    }

    @Test
    fun `窗口内生效，过期失效`() {
        window.mark()
        assertTrue(window.active())
        now += 4_999L
        assertTrue(window.active())
        now += 1L
        assertFalse(window.active())
    }

    @Test
    fun `起播一次就作废`() {
        window.mark()
        assertTrue(window.active())
        window.clear()
        assertFalse(window.active())
    }

    @Test
    fun `连续 seek 顺延窗口`() {
        window.mark()
        now += 4_000L
        window.mark()
        now += 4_000L
        assertTrue(window.active())
    }
}

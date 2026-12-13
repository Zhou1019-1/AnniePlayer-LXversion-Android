package com.annieplayer.annie_music.kt.core.audio

import android.os.SystemClock

internal class SeekFastStart(
    private val windowMs: Long = 5_000L,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {

    private var untilMs = Long.MIN_VALUE

    fun mark() {
        untilMs = clock() + windowMs
    }

    fun active(): Boolean = clock() < untilMs

    fun clear() {
        untilMs = Long.MIN_VALUE
    }
}

package com.annieplayer.annie_music.kt.core.audio

import androidx.media3.common.C
import dev.usbdac.BitPerfectState
import dev.usbdac.DacErrorCode
import dev.usbdac.DacException
import dev.usbdac.PcmOutput
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakePcmOutput : PcmOutput {

    var capacityBytes: Int = Int.MAX_VALUE
    var failWrites = false
    var played: Long = 0L
    var latency: Long = 0L
    var drained = true
    var written = 0
    var flushed = 0
    var playCalls = 0
    var pauseCalls = 0
    var drainCalls = 0
    var closed = 0

    override fun write(buffer: ByteBuffer): Int {
        if (failWrites) {
            throw DacException(DacErrorCode.TRANSFER, "bus")
        }
        val want = buffer.remaining()
        val take = minOf(want, capacityBytes)
        buffer.position(buffer.position() + take)
        written += take
        latency += take.toLong()
        return take
    }

    override val writableBytes: Int get() = capacityBytes

    override fun play() {
        playCalls++
    }

    override fun pause() {
        pauseCalls++
    }

    override fun flush() {
        flushed++
        latency = 0L
        played = 0L
    }

    override fun drain() {
        drainCalls++
    }

    override val isDrained: Boolean get() = drained

    override val playedFrames: Long get() = played

    override val latencyFrames: Long get() = latency

    override val bitPerfect: StateFlow<BitPerfectState> = MutableStateFlow(BitPerfectState.Verified)

    override fun close() {
        closed++
    }
}

class UsbdacPortTest {

    private fun buf(n: Int): ByteBuffer = ByteBuffer.allocateDirect(n)

    @Test
    fun write_anchors_position_and_tracks_played_frames() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)

        assertTrue(port.write(buf(384), 1_000_000L, 1))
        assertEquals(1_000_000L, port.positionUs(false))

        fake.played = 4_800L
        assertEquals(1_100_000L, port.positionUs(false))
    }

    @Test
    fun position_is_unset_before_the_first_timestamped_write() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        assertEquals(C.TIME_UNSET, port.positionUs(false))
        port.write(buf(384), C.TIME_UNSET, 1)
        assertEquals(C.TIME_UNSET, port.positionUs(false))
    }

    @Test
    fun a_full_output_asks_for_the_same_block_again() {
        val fake = FakePcmOutput()
        fake.capacityBytes = 0
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        assertFalse(port.write(buf(384), 0L, 1))
        assertTrue(port.isHealthy())
    }

    @Test
    fun a_failed_write_marks_the_port_unhealthy() {
        val fake = FakePcmOutput()
        fake.failWrites = true
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        assertFalse(port.write(buf(384), 0L, 1))
        assertFalse(port.isHealthy())
        fake.failWrites = false
        assertFalse(port.write(buf(384), 0L, 1))
    }

    @Test
    fun end_of_stream_waits_for_the_drain_to_finish() {
        val fake = FakePcmOutput()
        fake.drained = false
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.write(buf(384), 0L, 1)
        assertFalse(port.isEnded())
        port.playToEndOfStream()
        assertEquals(1, fake.drainCalls)
        assertFalse(port.isEnded())
        fake.drained = true
        assertTrue(port.isEnded())
    }

    @Test
    fun flush_clears_the_anchor_until_the_next_write() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.write(buf(384), 5_000_000L, 1)
        port.flush(false)
        assertEquals(1, fake.flushed)
        assertEquals(C.TIME_UNSET, port.positionUs(false))
        port.write(buf(384), 9_000_000L, 1)
        assertEquals(9_000_000L, port.positionUs(false))
    }

    @Test
    fun discontinuity_re_anchors_on_the_next_write_without_dropping_audio() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.write(buf(384), 1_000_000L, 1)
        fake.played = 480L
        port.onTimelineDiscontinuity()
        assertEquals(0, fake.flushed)
        port.write(buf(384), 7_000_000L, 1)
        assertEquals(7_000_000L, port.positionUs(false))
    }

    @Test
    fun pending_data_follows_the_library_latency() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        assertFalse(port.hasPendingData())
        port.write(buf(384), 0L, 1)
        assertTrue(port.hasPendingData())
        port.flush(false)
        assertFalse(port.hasPendingData())
    }

    @Test
    fun release_closes_the_output() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.release()
        assertEquals(1, fake.closed)
    }

    @Test
    fun play_and_pause_reach_the_output() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.play()
        port.pause()
        assertEquals(1, fake.playCalls)
        assertEquals(1, fake.pauseCalls)
    }

    @Test
    fun a_paused_flush_keeps_the_bus_silent() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.flush(false)
        assertEquals(0, fake.playCalls)
        assertEquals(1, fake.pauseCalls)
    }

    @Test
    fun a_playing_flush_resumes_the_bus() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.flush(true)
        assertEquals(1, fake.playCalls)
        assertEquals(0, fake.pauseCalls)
    }

    @Test
    fun reset_does_not_start_the_bus() {
        val fake = FakePcmOutput()
        val port = UsbdacPort(fake, counterRateHz = 48_000, path = SinkKind.usbUac)
        port.reset()
        assertEquals(0, fake.playCalls)
    }
}

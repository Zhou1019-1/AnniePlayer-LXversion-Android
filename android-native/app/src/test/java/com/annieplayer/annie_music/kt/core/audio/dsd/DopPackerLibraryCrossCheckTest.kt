package com.annieplayer.annie_music.kt.core.audio.dsd

import dev.usbdac.BitPerfectState
import dev.usbdac.DopInputOutput
import dev.usbdac.DsdDopOutput
import dev.usbdac.PcmOutput
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class DopPackerLibraryCrossCheckTest {

    private class Sink : PcmOutput {
        val bytes = ByteArrayOutputStream()

        override fun write(buffer: ByteBuffer): Int {
            val n = buffer.remaining()
            val chunk = ByteArray(n)
            buffer.get(chunk)
            bytes.write(chunk)
            return n
        }

        override val writableBytes: Int get() = 1 shl 16

        override fun play() = Unit

        override fun pause() = Unit

        override fun flush() = Unit

        override fun drain() = Unit

        override val isDrained: Boolean get() = true

        override val playedFrames: Long get() = 0L

        override val latencyFrames: Long get() = 0L

        override val bitPerfect: StateFlow<BitPerfectState> =
            MutableStateFlow(BitPerfectState.Unverifiable("test"))

        override fun close() = Unit
    }

    private fun interleaved(frames: Int): ByteArray =
        ByteArray(frames * 4) { (0x11 + it).toByte() }

    @Test
    fun `与库的 DoP 编码器逐字节一致`() {
        val frames = 6
        val dsd = interleaved(frames)
        val ours = ByteArray(frames * DopPacker.BYTES_PER_FRAME)
        assertEquals(frames * DopPacker.BYTES_PER_FRAME, DopPacker.pack(dsd, 0, frames, ours, 0))

        val sink = Sink()
        val library = DsdDopOutput(sink, 2, 3, true)
        val buffer = ByteBuffer.wrap(dsd)
        assertEquals(buffer.capacity(), library.write(buffer))
        library.drain()

        assertArrayEquals(sink.bytes.toByteArray(), ours)
    }

    @Test
    fun `库的 DoP 校验器接受我们产出的字节`() {
        val frames = 8
        val dsd = interleaved(frames)
        val ours = ByteArray(frames * DopPacker.BYTES_PER_FRAME)
        DopPacker.pack(dsd, 0, frames, ours, 0)

        val sink = Sink()
        val validator = DopInputOutput(sink, 2, 3)
        val buffer = ByteBuffer.wrap(ours)
        assertEquals(buffer.capacity(), validator.write(buffer))
        assertEquals(frames * 2 * 2, sink.bytes.size())
    }
}

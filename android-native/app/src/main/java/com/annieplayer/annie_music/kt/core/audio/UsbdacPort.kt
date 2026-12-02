package com.annieplayer.annie_music.kt.core.audio

import androidx.media3.common.C
import dev.usbdac.DacException
import dev.usbdac.PcmOutput
import java.nio.ByteBuffer

internal class UsbdacPort(
    private val output: PcmOutput,
    private val counterRateHz: Int,
    override val path: SinkKind,
    private val onFailure: (String) -> Unit = {},
    private val dacVolume: dev.usbdac.DacVolume? = null,
    private val packing: com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing =
        com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.PCM,
) : OutputPort {

    private var anchorUs: Long = C.TIME_UNSET
    private var anchorFrames: Long = 0L
    private var resync = true
    private var ended = false
    private var failed = false

    init {
        attachVolume()
    }

    private fun attachVolume() {
        val volume = dacVolume
        if (volume == null) {
            ExclusiveVolume.attachHardware(null, null)
            return
        }
        val range = volume.range
        val caps = HardwareVolumeCaps(
            min = (range.minDb * 256.0).toInt(),
            max = (range.maxDb * 256.0).toInt(),
            step = (range.resDb * 256.0).toInt().coerceAtLeast(1),
            value = (volume.state.value.db * 256.0).toInt().coerceIn(
                (range.minDb * 256.0).toInt(),
                (range.maxDb * 256.0).toInt(),
            ),
        )
        ExclusiveVolume.attachHardware(caps) { quarterDb ->
            runCatching { volume.setDb(quarterDb / 256.0) }
        }
    }

    private fun fail(where: String, error: DacException): Boolean {
        if (!failed) {
            failed = true
            val line = "usbdac: $where ${error.code} ${error.detail}"
            UsbdacNotes.lastFailure = line
            onFailure(line)
        }
        return false
    }

    private fun anchor(presentationTimeUs: Long) {
        if (presentationTimeUs == C.TIME_UNSET) {
            return
        }
        anchorUs = presentationTimeUs
        anchorFrames = output.playedFrames
        resync = false
    }

    @Synchronized
    override fun write(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (failed) {
            return false
        }
        val need = buffer.remaining()
        if (need <= 0) {
            return true
        }
        val room = output.writableBytes
        if (packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.PCM) {
            if (room < need) {
                return false
            }
        }
        if (resync) {
            anchor(presentationTimeUs)
        }
        if (packing != com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.PCM) {
            return writeRawDsd(buffer, presentationTimeUs)
        }
        val taken = try {
            output.write(buffer)
        } catch (e: DacException) {
            fail("write", e)
            0
        }
        if (taken < need) {
            fail(
                "partial",
                DacException(dev.usbdac.DacErrorCode.INVALID_STATE, "took $taken of $need bytes"),
            )
            return false
        }
        return true
    }

    private val rawIn = java.io.ByteArrayOutputStream(64 * 1024)

    private val rawOut = java.io.ByteArrayOutputStream(64 * 1024)

    private fun writeRawDsd(buffer: ByteBuffer, presentationTimeUs: Long): Boolean {
        val unitIn = if (packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.DOP) {
            com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.BYTES_PER_FRAME
        } else {
            com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.BYTES_PER_PAIR
        }
        val units = buffer.remaining() / unitIn
        if (units <= 0) {
            return false
        }
        val outBytes = if (packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.DOP) {
            units * com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.DSD_BYTES_PER_FRAME * 2
        } else {
            units * com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.BYTES_PER_WORD * 2
        }
        if (output.writableBytes < outBytes) {
            return false
        }
        rawIn.reset()
        val src = ByteArray(units * unitIn)
        val view = buffer.duplicate()
        view.get(src, 0, src.size)
        rawIn.write(src, 0, src.size)
        rawOut.reset()
        val out = ByteArray(outBytes)
        val produced = if (packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.DOP) {
            com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.unpackDopFrames(src, 0, units, out, 0)
        } else {
            com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.unpackNativeWords(
                src,
                0,
                units,
                out,
                0,
                packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.NATIVE_BE,
            )
        }
        if (produced <= 0) {
            fail("dsd", DacException(dev.usbdac.DacErrorCode.INVALID_ARGUMENT, "unpack failed"))
            buffer.position(buffer.position() + src.size)
            return false
        }
        rawOut.write(out, 0, produced)
        val chunk = ByteBuffer.allocateDirect(produced)
        chunk.put(out, 0, produced)
        chunk.flip()
        val taken = try {
            output.write(chunk)
        } catch (e: DacException) {
            fail("write-dsd", e)
            0
        }
        if (taken != produced) {
            fail(
                "partial-dsd",
                DacException(dev.usbdac.DacErrorCode.INVALID_STATE, "took $taken of $produced bytes"),
            )
            return false
        }
        buffer.position(buffer.position() + src.size)
        return true
    }

    override fun positionUs(sourceEnded: Boolean): Long {
        val base = anchorUs
        if (base == C.TIME_UNSET || counterRateHz <= 0) {
            return C.TIME_UNSET
        }
        val played = output.playedFrames - anchorFrames
        return base + played * 1_000_000L / counterRateHz
    }

    override fun play() {
        if (failed) {
            return
        }
        try {
            output.play()
        } catch (e: DacException) {
            fail("ctl", e)
        }
    }

    override fun pause() {
        if (failed) {
            return
        }
        try {
            output.pause()
        } catch (e: DacException) {
            fail("ctl", e)
        }
    }

    @Synchronized
    override fun flush(playRequested: Boolean) {
        try {
            output.flush()
        } catch (e: DacException) {
            fail("ctl", e)
        }
        anchorUs = C.TIME_UNSET
        anchorFrames = output.playedFrames
        resync = true
        ended = false
    }

    override fun onTimelineDiscontinuity() {
        resync = true
    }

    override fun reset() {
        flush(true)
    }

    override fun release() {
        ExclusiveVolume.attachHardware(null, null)
        try {
            output.close()
        } catch (e: DacException) {
            fail("ctl", e)
        }
    }

    override fun playToEndOfStream() {
        if (ended) {
            return
        }
        ended = true
        try {
            output.drain()
        } catch (e: DacException) {
            fail("ctl", e)
        }
    }

    override fun isEnded(): Boolean = ended && output.isDrained

    override fun hasPendingData(): Boolean = output.latencyFrames > 0L

    override fun isHealthy(): Boolean = !failed
}

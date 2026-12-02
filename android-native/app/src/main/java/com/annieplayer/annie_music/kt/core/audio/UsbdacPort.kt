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
        if (room < need) {
            return false
        }
        if (resync) {
            anchor(presentationTimeUs)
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

    override fun setVolumeMultiplier(multiplier: Float) {
        val volume = dacVolume ?: return
        if (failed) {
            return
        }
        runCatching {
            val range = volume.range
            val attenuation = 20.0 * kotlin.math.log10(multiplier.coerceIn(0.001f, 1f).toDouble())
            val db = (range.maxDb + attenuation).coerceIn(range.minDb, range.maxDb)
            volume.setDb(db)
        }
    }
}

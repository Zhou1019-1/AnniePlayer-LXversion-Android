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
    private val note: (String) -> Unit = {},
    private val dacVolume: dev.usbdac.DacVolume? = null,
    private val packing: com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing =
        com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.PCM,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val frameBytes: Int = 0,
    private val pcmEncoding: Int = 0,
) : OutputPort {

    private var anchorUs: Long = C.TIME_UNSET
    private var anchorFrames: Long = 0L
    private var resync = true
    private var ended = false
    private var failed = false
    private var released = false
    private var blockedLogged = false
    private var wroteLogged = false
    private var volumeAttached = false
    private var srcBytes: ByteArray? = null
    private var outBytes: ByteArray? = null
    private var gainBytes: ByteArray? = null
    private var chunkBuf: ByteBuffer? = null
    private var paused = false
    private var lastPlayed = 0L
    private var lastProgressAt = 0L

    private var lastWriteAt = 0L

    init {
        if (dacVolume != null) {
            attachVolume()
            volumeAttached = true
        }
    }

    private fun attachVolume() {
        val volume = dacVolume ?: return
        val range = volume.range
        val reported = volume.state.value.db
        UsbdacNotes.lastVolumeNote =
            "range min=${range.minDb} max=${range.maxDb} res=${range.resDb} cur=$reported"
        if (!range.minDb.isFinite() || !range.maxDb.isFinite()) {
            ExclusiveVolume.attachHardware(null, null)
            return
        }
        val lo = (range.minDb * 256.0).toInt()
        val hi = (range.maxDb * 256.0).toInt()
        val cur = if (reported.isFinite()) {
            (reported * 256.0).toInt().coerceIn(lo, hi)
        } else {
            hi
        }
        ExclusiveVolume.attachHardware(
            HardwareVolumeCaps(min = lo, max = hi, value = cur),
        ) { quarterDb ->
            runCatching { volume.setDb(quarterDb / 256.0) }
        }
        UsbdacNotes.lastVolumeNote += " →db=${ExclusiveVolume.state.value.effectiveDb}"
    }

    private fun fail(where: String, error: DacException): Boolean {
        if (!failed && !released) {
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

    private fun checkProgress() {
        if (failed || released || paused) {
            return
        }
        val played = runCatching { output.playedFrames }.getOrDefault(lastPlayed)
        val now = nowMs()
        val sinceWrite = if (lastWriteAt == 0L) 0L else now - lastWriteAt
        lastWriteAt = now
        if (sinceWrite > STALL_MS) {
            lastProgressAt = 0L
            lastPlayed = played
            return
        }
        if (played > lastPlayed) {
            lastPlayed = played
            lastProgressAt = 0L
            return
        }
        if (lastProgressAt == 0L) {
            lastProgressAt = now
            return
        }
        val stalled = now - lastProgressAt
        if (stalled > STALL_MS) {
            fail("stall", DacException(dev.usbdac.DacErrorCode.TRANSFER, "playedFrames 停住 ${stalled}ms"))
        }
    }

    @Synchronized
    override fun write(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (failed || released) {
            return false
        }
        checkProgress()
        if (failed) {
            return false
        }
        val need = buffer.remaining()
        if (need <= 0) {
            return true
        }
        if (resync) {
            anchor(presentationTimeUs)
        }
        if (packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.NATIVE_BE ||
            packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.NATIVE_LE
        ) {
            return writeNativeDsd(buffer)
        }
        if (packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.DOP_PADDED) {
            return writePaddedDop(buffer)
        }
        val room = output.writableBytes
        if (room <= 0) {
            return false
        }
        val before = buffer.position()
        val usable = if (frameBytes > 1) need - (need % frameBytes) else need
        if (usable <= 0) {
            buffer.position(before + need)
            return true
        }
        val take = minOf(room, usable)
        val gain = ExclusiveVolume.linear
        if (gain < 0.9999f && PcmGain.sampleBytes(pcmEncoding) > 0) {
            scaledWrite(buffer, before, take, gain)
        } else {
            val slice = buffer.duplicate()
            slice.limit(before + take)
            try {
                output.write(slice)
            } catch (e: DacException) {
                fail("write", e)
            }
            buffer.position(slice.position())
        }
        val tail = buffer.remaining()
        if (tail in 1 until frameBytes) {
            buffer.position(buffer.position() + tail)
        }
        if (!wroteLogged && buffer.position() > before) {
            wroteLogged = true
            note("首块写入 ${buffer.position() - before}/$need played=${output.playedFrames} ${probe(buffer, before, buffer.position())}")
        }
        return buffer.remaining() == 0
    }

    private fun scaledWrite(buffer: ByteBuffer, from: Int, take: Int, gain: Float) {
        val bytes = gainBytes?.takeIf { it.size >= take }
            ?: ByteArray(take).also { gainBytes = it }
        val view = buffer.duplicate()
        view.position(from)
        view.get(bytes, 0, take)
        PcmGain.scale(bytes, 0, take, pcmEncoding, gain)
        val chunk = chunkBuf?.takeIf { it.capacity() >= take }
            ?: ByteBuffer.allocateDirect(take).also { chunkBuf = it }
        chunk.clear()
        chunk.put(bytes, 0, take)
        chunk.flip()
        val taken = try {
            output.write(chunk)
        } catch (e: DacException) {
            fail("write", e)
            0
        }
        buffer.position(from + minOf(take, taken))
    }

    private fun writeNativeDsd(buffer: ByteBuffer): Boolean {
        val unitIn = com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.BYTES_PER_PAIR
        val unitOut = com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.BYTES_PER_WORD * 2
        val room = output.writableBytes
        if (room <= 0) {
            return false
        }
        val units = minOf(buffer.remaining() / unitIn, room / unitOut)
        if (units <= 0) {
            if (!blockedLogged) {
                blockedLogged = true
                note("DSD 无法写入：room=$room remain=${buffer.remaining()} unitIn=$unitIn unitOut=$unitOut")
            }
            return false
        }
        val srcSize = units * unitIn
        val outSize = units * unitOut
        val src = srcBytes?.takeIf { it.size >= srcSize } ?: ByteArray(srcSize).also { srcBytes = it }
        val out = outBytes?.takeIf { it.size >= outSize } ?: ByteArray(outSize).also { outBytes = it }
        val view = buffer.duplicate()
        view.get(src, 0, srcSize)
        val produced = com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.unpackNativeWords(
            src,
            0,
            units,
            out,
            0,
            packing == com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.NATIVE_BE,
        )
        if (produced <= 0) {
            fail("dsd", DacException(dev.usbdac.DacErrorCode.INVALID_ARGUMENT, "unpack failed"))
            return false
        }
        val chunk = chunkBuf?.takeIf { it.capacity() >= produced } ?: ByteBuffer.allocateDirect(produced).also { chunkBuf = it }
        chunk.clear()
        chunk.put(out, 0, produced)
        chunk.flip()
        val taken = try {
            output.write(chunk)
        } catch (e: DacException) {
            fail("write-dsd", e)
            0
        }
        if (taken <= 0) {
            return false
        }
        val consumedUnits = minOf(units, taken / unitOut)
        buffer.position(buffer.position() + consumedUnits * unitIn)
        if (!wroteLogged) {
            wroteLogged = true
            note("首块 DSD 写入 in=${consumedUnits * unitIn} out=$taken played=${output.playedFrames}")
        }
        return buffer.remaining() == 0
    }

    override fun positionUs(sourceEnded: Boolean): Long {
        checkProgress()
        if (released) {
            return C.TIME_UNSET
        }
        val base = anchorUs
        if (base == C.TIME_UNSET || counterRateHz <= 0) {
            return C.TIME_UNSET
        }
        val played = output.playedFrames - anchorFrames
        return base + played * 1_000_000L / counterRateHz
    }

    override fun play() {
        if (failed || released) {
            return
        }
        paused = false
        lastProgressAt = 0L
        try {
            output.play()
        } catch (e: DacException) {
            fail("ctl", e)
        }
    }

    override fun pause() {
        if (failed || released) {
            return
        }
        paused = true
        try {
            output.pause()
        } catch (e: DacException) {
            fail("ctl", e)
        }
    }

    @Synchronized
    override fun flush(playRequested: Boolean) {
        if (released) {
            return
        }
        runCatching { output.flush() }
        paused = !playRequested
        runCatching { if (playRequested) output.play() else output.pause() }
        anchorUs = C.TIME_UNSET
        anchorFrames = 0L
        resync = true
        ended = false
        lastPlayed = 0L
        lastProgressAt = 0L
    }

    override fun onTimelineDiscontinuity() {
        resync = true
    }

    override fun reset() {
        flush(false)
    }

    @Synchronized
    override fun release() {
        if (released) {
            return
        }
        released = true
        if (volumeAttached) {
            ExclusiveVolume.attachHardware(null, null)
            volumeAttached = false
        }
        val closeError = runCatching { output.close() }.exceptionOrNull()
        if (closeError != null) {
            UsbdacNotes.lastFailure =
                "usbdac: close ${closeError::class.java.simpleName} ${closeError.message}"
        }
    }

    override fun playToEndOfStream() {
        if (ended || released) {
            return
        }
        ended = true
        runCatching { output.drain() }
    }

    override fun isEnded(): Boolean = ended && !released && output.isDrained

    override fun hasPendingData(): Boolean {
        checkProgress()
        return !released && output.latencyFrames > 0L
    }

    override fun isHealthy(): Boolean = !failed && !released

    fun pendingUs(): Long {
        if (released || counterRateHz <= 0) {
            return 0L
        }
        val frames = output.latencyFrames
        return if (frames <= 0L) 0L else frames * 1_000_000L / counterRateHz
    }

    private fun writePaddedDop(buffer: ByteBuffer): Boolean {
        val unitIn = com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.DOP_FRAME_IN
        val unitOut = com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.DOP_FRAME_OUT
        val room = output.writableBytes
        if (room <= 0) {
            return false
        }
        val units = minOf(buffer.remaining() / unitIn, room / unitOut)
        if (units <= 0) {
            val tail = buffer.remaining()
            if (tail in 1 until unitIn) {
                buffer.position(buffer.position() + tail)
                return true
            }
            return false
        }
        val srcSize = units * unitIn
        val outSize = units * unitOut
        val src = srcBytes?.takeIf { it.size >= srcSize } ?: ByteArray(srcSize).also { srcBytes = it }
        val out = outBytes?.takeIf { it.size >= outSize } ?: ByteArray(outSize).also { outBytes = it }
        val view = buffer.duplicate()
        view.get(src, 0, srcSize)
        val produced = com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.padDopFrames(src, 0, units, out, 0)
        if (produced <= 0) {
            fail("dsd", DacException(dev.usbdac.DacErrorCode.INVALID_ARGUMENT, "pad failed"))
            return false
        }
        val chunk = chunkBuf?.takeIf { it.capacity() >= produced } ?: ByteBuffer.allocateDirect(produced).also { chunkBuf = it }
        chunk.clear()
        chunk.put(out, 0, produced)
        chunk.flip()
        val before = buffer.position()
        val taken = try {
            output.write(chunk)
        } catch (e: DacException) {
            fail("write-dsd", e)
            0
        }
        if (taken <= 0) {
            return false
        }
        val consumedUnits = minOf(units, taken / unitOut)
        buffer.position(before + consumedUnits * unitIn)
        val left = buffer.remaining()
        if (left in 1 until unitIn) {
            buffer.position(buffer.position() + left)
        }
        if (!wroteLogged) {
            wroteLogged = true
            note("首块 DSD 写入 in=${consumedUnits * unitIn} out=$taken played=${output.playedFrames} ${probe(out, 0, produced)}")
        }
        return buffer.remaining() == 0
    }

    private fun probe(buf: ByteBuffer, from: Int, to: Int): String =
        probeRange(to - from) { buf.get(from + it) }

    private fun probe(out: ByteArray, from: Int, len: Int): String =
        probeRange(len) { out[from + it] }

    private fun probeRange(n: Int, at: (Int) -> Byte): String {
        if (n <= 0) return "n=0"
        var nz = 0
        var h = -0x7ee3623b
        val head = StringBuilder()
        val lim = minOf(n, 8)
        for (i in 0 until n) {
            val b = at(i).toInt() and 0xFF
            if (b != 0) nz++
            h = (h xor b) * 0x01000193
            if (i < lim) {
                if (i > 0) head.append(' ')
                head.append(Integer.toHexString(b or 0x100).substring(1))
            }
        }
        return "nz=$nz/$n h=${Integer.toHexString(h)} head=$head"
    }

    private companion object {
        const val STALL_MS = 1500L
    }
}

package com.annieplayer.annie_music.kt.core.audio

import androidx.media3.common.C
import com.annieplayer.annie_music.kt.core.audio.dsd.DsdTransport
import dev.usbdac.DacCapabilities
import dev.usbdac.DacErrorCode
import dev.usbdac.LinkSpeed
import dev.usbdac.OutputKind
import dev.usbdac.RatePolicy
import dev.usbdac.StreamEncoding
import dev.usbdac.UacVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbdacBridgeTest {

    private fun caps(
        pcmRates: List<Int> = listOf(44100, 48000, 96000, 192000),
        bitDepths: List<Int> = listOf(16, 24, 32),
        channels: List<Int> = listOf(2),
        dop: Boolean = false,
        dopMax: Int? = null,
        nativeDsd: Boolean = false,
        nativeRates: List<Int> = emptyList(),
        feedback: Boolean = true,
        volume: Boolean = true,
    ) = DacCapabilities(
        uacVersion = UacVersion.V2,
        linkSpeed = LinkSpeed.HIGH,
        altSettings = emptyList(),
        pcmSampleRates = pcmRates,
        pcmBitDepths = bitDepths,
        channelCounts = channels,
        supportsPcm = true,
        supportsDop = dop,
        dopMaxDsdBitRate = dopMax,
        supportsNativeDsd = nativeDsd,
        nativeDsdBitRates = nativeRates,
        hasExplicitFeedback = feedback,
        volume = null,
        hasHardwareVolume = volume,
        hasMute = volume,
    )

    @Test
    fun pcm_request_carries_rate_depth_and_channels() {
        val request = usbdacRequest(
            sampleRate = 96000,
            channels = 2,
            bitDepth = 24,
            dsdBitRate = null,
            transport = DsdTransport.pcm,
            ratePolicy = RatePolicy.EXACT,
        )
        assertEquals(StreamEncoding.PCM, request.encoding)
        assertEquals(96000, request.sampleRate)
        assertEquals(24, request.bitDepth)
        assertEquals(2, request.channels)
        assertNull(request.dsdBitRate)
    }

    @Test
    fun dop_request_uses_bit_rate_div_16_carrier() {
        val request = usbdacRequest(
            sampleRate = 44100,
            channels = 2,
            bitDepth = 16,
            dsdBitRate = 2_822_400,
            transport = DsdTransport.dop,
            ratePolicy = RatePolicy.EXACT,
        )
        assertEquals(StreamEncoding.DOP, request.encoding)
        assertEquals(176_400, request.sampleRate)
        assertEquals(24, request.bitDepth)
        assertEquals(2_822_400, request.dsdBitRate)
    }

    @Test
    fun native_request_has_no_pcm_rate() {
        val request = usbdacRequest(
            sampleRate = 44100,
            channels = 2,
            bitDepth = 16,
            dsdBitRate = 5_644_800,
            transport = DsdTransport.native,
            ratePolicy = RatePolicy.NEAREST_SUPPORTED,
        )
        assertEquals(StreamEncoding.DSD_NATIVE, request.encoding)
        assertEquals(5_644_800, request.dsdBitRate)
        assertEquals(RatePolicy.NEAREST_SUPPORTED, request.ratePolicy)
    }

    @Test
    fun transfer_and_control_are_retried() {
        assertEquals(UsbdacOutcome.RETRY, usbdacOutcome(DacErrorCode.TRANSFER))
        assertEquals(UsbdacOutcome.RETRY, usbdacOutcome(DacErrorCode.CONTROL))
    }

    @Test
    fun unsupported_and_clock_unverified_go_to_resample() {
        assertEquals(UsbdacOutcome.RESAMPLE, usbdacOutcome(DacErrorCode.UNSUPPORTED))
        assertEquals(UsbdacOutcome.RESAMPLE, usbdacOutcome(DacErrorCode.CLOCK_UNVERIFIED))
        assertEquals(UsbdacOutcome.RESAMPLE, usbdacOutcome(DacErrorCode.IMPLICIT_FEEDBACK_UNSUPPORTED))
    }

    @Test
    fun platform_and_fatal_are_separated() {
        assertEquals(UsbdacOutcome.PLATFORM, usbdacOutcome(DacErrorCode.CLAIM))
        assertEquals(UsbdacOutcome.PLATFORM, usbdacOutcome(DacErrorCode.PERMISSION_DENIED))
        assertEquals(UsbdacOutcome.PLATFORM, usbdacOutcome(DacErrorCode.VOLUME_UNAVAILABLE))
        assertEquals(UsbdacOutcome.FATAL, usbdacOutcome(DacErrorCode.DEVICE_LOST))
        assertEquals(UsbdacOutcome.FATAL, usbdacOutcome(DacErrorCode.INVALID_ARGUMENT))
    }

    @Test
    fun every_error_code_has_an_outcome() {
        val mapped = DacErrorCode.entries.map { usbdacOutcome(it) }
        assertEquals(DacErrorCode.entries.size, mapped.size)
    }

    @Test
    fun resample_only_when_rates_differ() {
        assertFalse(usbdacNeedsResample(44100, 44100))
        assertTrue(usbdacNeedsResample(44100, 48000))
        assertFalse(usbdacNeedsResample(0, 48000))
    }

    @Test
    fun dsd_chain_prefers_native_then_dop_then_pcm() {
        val probe = usbdacProbe(caps(dop = true, dopMax = 2_822_400, nativeDsd = true, nativeRates = listOf(2_822_400)))
        assertEquals(
            listOf(DsdTransport.native, DsdTransport.dop, DsdTransport.pcm),
            usbdacDsdChain(probe, 2_822_400),
        )
    }

    @Test
    fun dsd_chain_skips_native_when_bit_rate_not_declared() {
        val probe = usbdacProbe(caps(dop = true, dopMax = 5_644_800, nativeDsd = true, nativeRates = listOf(2_822_400)))
        assertEquals(
            listOf(DsdTransport.dop, DsdTransport.pcm),
            usbdacDsdChain(probe, 5_644_800),
        )
    }

    @Test
    fun dsd_chain_skips_dop_above_its_ceiling() {
        val probe = usbdacProbe(caps(dop = true, dopMax = 2_822_400))
        assertEquals(listOf(DsdTransport.pcm), usbdacDsdChain(probe, 5_644_800))
    }

    @Test
    fun dsd_chain_without_any_dsd_support_is_pcm_only() {
        val probe = usbdacProbe(caps())
        assertEquals(listOf(DsdTransport.pcm), usbdacDsdChain(probe, 2_822_400))
    }

    @Test
    fun rate_selection_falls_to_lower_declared_rate() {
        val probe = usbdacProbe(caps(pcmRates = listOf(44100, 48000, 96000)))
        assertEquals(96000 to true, usbdacRateForDac(probe, 192000))
        assertEquals(48000 to false, usbdacRateForDac(probe, 48000))
    }

    @Test
    fun rate_selection_goes_up_when_nothing_is_below() {
        val probe = usbdacProbe(caps(pcmRates = listOf(48000, 96000)))
        assertEquals(48000 to true, usbdacRateForDac(probe, 44100))
    }

    @Test
    fun probe_copies_capabilities() {
        val probe = usbdacProbe(caps(pcmRates = listOf(44100), bitDepths = listOf(16), channels = listOf(2), feedback = false, volume = false))
        assertEquals(listOf(44100), probe.pcmRates)
        assertEquals(listOf(16), probe.pcmBitDepths)
        assertEquals(listOf(2), probe.channelCounts)
        assertFalse(probe.hasExplicitFeedback)
        assertFalse(probe.hasHardwareVolume)
        assertEquals(UacVersion.V2, probe.uacVersion)
    }

    @Test
    fun output_kind_maps_to_our_sink_kind() {
        assertEquals(SinkKind.usbUac, usbdacSinkKind(OutputKind.DIRECT_USB))
        assertEquals(SinkKind.oboe, usbdacSinkKind(OutputKind.AAUDIO_EXCLUSIVE))
        assertEquals(SinkKind.audioTrack, usbdacSinkKind(OutputKind.ANDROID_BIT_PERFECT))
        assertEquals(SinkKind.audioTrack, usbdacSinkKind(OutputKind.ANDROID_STANDARD))
    }

    @Test
    fun pcm_encoding_maps_to_library_bit_depth() {
        assertEquals(16, usbdacBitDepth(C.ENCODING_PCM_16BIT))
        assertEquals(24, usbdacBitDepth(C.ENCODING_PCM_24BIT))
        assertEquals(32, usbdacBitDepth(C.ENCODING_PCM_32BIT))
        assertNull(usbdacBitDepth(C.ENCODING_PCM_8BIT))
        assertNull(usbdacBitDepth(C.ENCODING_PCM_FLOAT))
    }

    @Test
    fun pcm_request_is_built_from_the_media3_format() {
        val request = usbdacPcmRequest(96_000, 2, C.ENCODING_PCM_24BIT, RatePolicy.NEAREST_SUPPORTED)
        assertEquals(96_000, request?.sampleRate)
        assertEquals(2, request?.channels)
        assertEquals(24, request?.bitDepth)
        assertEquals(RatePolicy.NEAREST_SUPPORTED, request?.ratePolicy)
    }

    @Test
    fun pcm_request_rejects_encodings_the_direct_path_cannot_take() {
        val float = usbdacPcmRequest(48_000, 2, C.ENCODING_PCM_FLOAT, RatePolicy.EXACT)
        assertEquals(StreamEncoding.PCM_FLOAT32, float?.encoding)
        assertEquals(48_000, float?.sampleRate)
        assertNull(usbdacPcmRequest(48_000, 2, C.ENCODING_PCM_8BIT, RatePolicy.EXACT))
        assertNull(usbdacPcmRequest(0, 2, C.ENCODING_PCM_16BIT, RatePolicy.EXACT))
        assertNull(usbdacPcmRequest(48_000, 0, C.ENCODING_PCM_16BIT, RatePolicy.EXACT))
    }
}

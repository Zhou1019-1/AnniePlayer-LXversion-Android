package com.annieplayer.annie_music.kt.core.audio

import com.annieplayer.annie_music.kt.core.audio.dsd.DsdTransport
import androidx.media3.common.C
import dev.usbdac.DacCapabilities
import dev.usbdac.DacConfig
import dev.usbdac.DacErrorCode
import dev.usbdac.LinkSpeed
import dev.usbdac.OutputKind
import dev.usbdac.OutputPolicy
import dev.usbdac.RatePolicy
import dev.usbdac.StreamRequest
import dev.usbdac.UacVersion

internal data class UsbdacProbe(
    val pcmRates: List<Int>,
    val pcmBitDepths: List<Int>,
    val channelCounts: List<Int>,
    val supportsDop: Boolean,
    val supportsNativeDsd: Boolean,
    val nativeDsdBitRates: List<Int>,
    val dopMaxDsdBitRate: Int?,
    val hasHardwareVolume: Boolean,
    val hasExplicitFeedback: Boolean,
    val uacVersion: UacVersion,
    val linkSpeed: LinkSpeed,
)

internal fun usbdacProbe(caps: DacCapabilities): UsbdacProbe = UsbdacProbe(
    pcmRates = caps.pcmSampleRates,
    pcmBitDepths = caps.pcmBitDepths,
    channelCounts = caps.channelCounts,
    supportsDop = caps.supportsDop,
    supportsNativeDsd = caps.supportsNativeDsd,
    nativeDsdBitRates = caps.nativeDsdBitRates,
    dopMaxDsdBitRate = caps.dopMaxDsdBitRate,
    hasHardwareVolume = caps.hasHardwareVolume,
    hasExplicitFeedback = caps.hasExplicitFeedback,
    uacVersion = caps.uacVersion,
    linkSpeed = caps.linkSpeed,
)

internal fun usbdacRequest(
    sampleRate: Int,
    channels: Int,
    bitDepth: Int,
    dsdBitRate: Int?,
    transport: DsdTransport,
    ratePolicy: RatePolicy,
    dopBitDepth: Int = 24,
): StreamRequest = when (transport) {
    DsdTransport.native -> StreamRequest.dsdNative(
        dsdBitRate = dsdBitRate ?: 0,
        channels = channels,
        ratePolicy = ratePolicy,
    )

    DsdTransport.dop -> if (dopBitDepth == 24) {
        StreamRequest.dop(
            dsdBitRate = dsdBitRate ?: 0,
            channels = channels,
            ratePolicy = ratePolicy,
        )
    } else {
        StreamRequest(
            sampleRate = (dsdBitRate ?: 0) / 16,
            channels = channels,
            bitDepth = dopBitDepth,
            encoding = dev.usbdac.StreamEncoding.DOP,
            dsdBitRate = dsdBitRate,
            ratePolicy = ratePolicy,
        )
    }

    DsdTransport.pcm -> StreamRequest.pcm(
        sampleRate = sampleRate,
        channels = channels,
        bitDepth = bitDepth,
        ratePolicy = ratePolicy,
    )
}

internal fun usbdacDacConfig(
    allowFixedVolume: Boolean,
    dsdSubslot: Int? = null,
    dsdBigEndian: Boolean? = null,
): DacConfig = DacConfig(
    requireHardwareVolume = !allowFixedVolume,
    startupVolume = dev.usbdac.StartupVolume.Keep,
    handBack = dev.usbdac.HandBack.KEEP,
    clockReadbackPolicy = dev.usbdac.ClockReadbackPolicy.ALLOW_UNUSABLE_AFTER_SUCCESSFUL_SET,
    startThresholdMs = 40,
    dsdSubslot = dsdSubslot,
    dsdBigEndian = dsdBigEndian,
)

internal fun usbdacPolicy(
    takeOverDac: Boolean,
    allowConversion: Boolean,
    allowFixedVolume: Boolean,
    forceDirect: Boolean,
    dopConfirmed: Boolean = false,
    dsdSubslot: Int? = null,
    dsdBigEndian: Boolean? = null,
): OutputPolicy = OutputPolicy(
    allowDirectUsb = takeOverDac,
    force = if (forceDirect && takeOverDac) OutputKind.DIRECT_USB else null,
    allowConversion = allowConversion,
    dacConfig = usbdacDacConfig(allowFixedVolume, dsdSubslot, dsdBigEndian),
    dopSupport = if (dopConfirmed) {
        dev.usbdac.DopSupport.CONFIRMED
    } else {
        dev.usbdac.DopSupport.UNCONFIRMED
    },
)

internal enum class UsbdacOutcome {
    RETRY,
    RESAMPLE,
    PLATFORM,
    FATAL,
}

internal fun usbdacOutcome(code: DacErrorCode): UsbdacOutcome = when (code) {
    DacErrorCode.TRANSFER,
    DacErrorCode.CONTROL,
    -> UsbdacOutcome.RETRY

    DacErrorCode.UNSUPPORTED,
    DacErrorCode.CLOCK_UNVERIFIED,
    DacErrorCode.IMPLICIT_FEEDBACK_UNSUPPORTED,
    -> UsbdacOutcome.RESAMPLE

    DacErrorCode.CLAIM,
    DacErrorCode.BUSY,
    DacErrorCode.PLATFORM_UNSUPPORTED,
    DacErrorCode.PERMISSION_DENIED,
    DacErrorCode.OPEN_FAILED,
    DacErrorCode.VOLUME_UNAVAILABLE,
    DacErrorCode.EXCLUSIVE_UNAVAILABLE,
    DacErrorCode.CONFIGURATION_UNAVAILABLE,
    DacErrorCode.CONFIGURATION_SELECTION_FAILED,
    DacErrorCode.CONFIGURATION_RESTORE_FAILED,
    DacErrorCode.HOST_USB,
    -> UsbdacOutcome.PLATFORM

    DacErrorCode.DEVICE_LOST,
    DacErrorCode.INVALID_STATE,
    DacErrorCode.INVALID_ARGUMENT,
    DacErrorCode.RECONFIGURE_DRAIN_TIMEOUT,
    DacErrorCode.RECONFIGURE_UNUSABLE,
    DacErrorCode.UNKNOWN,
    -> UsbdacOutcome.FATAL
}

internal fun usbdacNeedsResample(sourceRate: Int, wireRate: Int): Boolean =
    sourceRate > 0 && wireRate > 0 && sourceRate != wireRate

internal fun usbdacDsdChain(probe: UsbdacProbe, dsdBitRate: Int): List<DsdTransport> = buildList {
    if (probe.supportsNativeDsd && (probe.nativeDsdBitRates.isEmpty() || dsdBitRate in probe.nativeDsdBitRates)) {
        add(DsdTransport.native)
    }
    if (probe.supportsDop) {
        val ceiling = probe.dopMaxDsdBitRate
        if (ceiling == null || dsdBitRate <= ceiling) {
            add(DsdTransport.dop)
        }
    }
    add(DsdTransport.pcm)
}

internal fun usbdacRateForDac(probe: UsbdacProbe, sourceRate: Int): Pair<Int, Boolean> {
    if (probe.pcmRates.isEmpty() || sourceRate in probe.pcmRates) {
        return sourceRate to false
    }
    val below = probe.pcmRates.filter { it <= sourceRate }.maxOrNull()
    if (below != null) {
        return below to true
    }
    val above = probe.pcmRates.filter { it > sourceRate }.minOrNull() ?: sourceRate
    return above to (above != sourceRate)
}

internal fun usbdacSinkKind(kind: OutputKind): SinkKind = when (kind) {
    OutputKind.DIRECT_USB -> SinkKind.usbUac
    OutputKind.AAUDIO_EXCLUSIVE -> SinkKind.oboe
    OutputKind.ANDROID_BIT_PERFECT -> SinkKind.audioTrack
    OutputKind.ANDROID_STANDARD -> SinkKind.audioTrack
}

internal fun usbdacBitDepth(pcmEncoding: Int): Int? = when (pcmEncoding) {
    C.ENCODING_PCM_16BIT -> 16
    C.ENCODING_PCM_24BIT -> 24
    C.ENCODING_PCM_32BIT -> 32
    else -> null
}

internal fun usbdacPcmRequest(
    sampleRate: Int,
    channels: Int,
    pcmEncoding: Int,
    ratePolicy: RatePolicy,
): StreamRequest? {
    if (sampleRate <= 0 || channels <= 0) {
        return null
    }
    if (pcmEncoding == C.ENCODING_PCM_FLOAT) {
        return StreamRequest.pcmFloat32(sampleRate, channels, ratePolicy)
    }
    val bitDepth = usbdacBitDepth(pcmEncoding) ?: return null
    return StreamRequest.pcm(
        sampleRate = sampleRate,
        channels = channels,
        bitDepth = bitDepth,
        ratePolicy = ratePolicy,
    )
}

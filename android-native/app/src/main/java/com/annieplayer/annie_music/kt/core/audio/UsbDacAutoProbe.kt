package com.annieplayer.annie_music.kt.core.audio

import com.annieplayer.annie_music.kt.core.audio.dsd.NATIVE_WORD_DIVISOR
import com.annieplayer.annie_music.kt.core.audio.dsd.UsbDacCaps
import dev.usbdac.DacErrorCode
import dev.usbdac.DacException
import dev.usbdac.RatePolicy
import dev.usbdac.SelectedOutput
import dev.usbdac.StreamEncoding
import dev.usbdac.StreamRequest

internal object UsbdacProbeMatrix {    val pcmRates: List<Int> = listOf(
        44_100, 48_000, 88_200, 96_000, 176_400,
        192_000, 352_800, 384_000, 705_600, 768_000,
    )

    val pcmDepths: List<Int> = listOf(16, 24)

    val commonRates: List<Int> = listOf(44_100, 48_000, 96_000, 192_000)

    val nativeBitRates: List<Int> = listOf(
        2_822_400, 5_644_800, 11_289_600, 22_579_200, 45_158_400,
    )

    val dopBitRates: List<Int> = listOf(2_822_400, 5_644_800)

    const val channels: Int = 2

    const val deadlineMs: Long = 15_000L
}

internal data class UsbdacNativeVariant(val subslot: Int, val bigEndian: Boolean) {
    val label: String get() = subslot.toString() + "B" + if (bigEndian) "be" else "le"
}

internal data class UsbdacProbeRecord(
    val vid: Int,
    val pid: Int,
    val probedAt: Long,
    val uacVersion: Int,
    val pcm16: Set<Int> = emptySet(),
    val pcm24: Set<Int> = emptySet(),
    val nativeBitRates: Set<Int> = emptySet(),
    val dopOpenOk: Set<Int> = emptySet(),
    val dopHeard: Set<Int> = emptySet(),
    val dopHeardKnown: Boolean = false,
    val nativeSettled: Boolean = false,
    val dopSettled: Boolean = false,
    val nativeVariants: Map<Int, UsbdacNativeVariant> = emptyMap(),
) {
    val key: String get() = "$vid:$pid"

    val display: String get() = Integer.toHexString(vid) + ":" + Integer.toHexString(pid)

    val pcmRates: Set<Int> get() = pcm16 + pcm24

    val hasAnyHit: Boolean
        get() = pcm16.isNotEmpty() || pcm24.isNotEmpty() ||
            nativeBitRates.isNotEmpty() || dopOpenOk.isNotEmpty()
}

internal data class UsbdacProbeStep(
    val label: String,
    val ok: Boolean,
    val detail: String,
    val transient: Boolean,
)

internal object UsbdacProbeCodec {

    const val PREFIX: String = "probe:"

    private const val FORMAT: String = "v2"

    private const val UNKNOWN: String = "-"

    fun encode(record: UsbdacProbeRecord): String = listOf(
        FORMAT,
        record.vid.toString(),
        record.pid.toString(),
        record.probedAt.toString(),
        record.uacVersion.toString(),
        rates(record.pcm16),
        rates(record.pcm24),
        rates(record.nativeBitRates),
        rates(record.dopOpenOk),
        if (record.dopHeardKnown) rates(record.dopHeard) else UNKNOWN,
        if (record.nativeSettled) "1" else "0",
        if (record.dopSettled) "1" else "0",
        variants(record.nativeVariants),
    ).joinToString("|")

    fun decode(raw: String?): UsbdacProbeRecord? {
        if (raw.isNullOrEmpty()) return null
        val parts = raw.split('|')
        if (parts.size != 13) return null
        if (parts[0] != FORMAT) return null
        val vid = parts[1].toIntOrNull() ?: return null
        val pid = parts[2].toIntOrNull() ?: return null
        val probedAt = parts[3].toLongOrNull() ?: return null
        val uac = parts[4].toIntOrNull() ?: return null
        val heard = parts[9]
        return UsbdacProbeRecord(
            vid = vid,
            pid = pid,
            probedAt = probedAt,
            uacVersion = uac,
            pcm16 = parseRates(parts[5]),
            pcm24 = parseRates(parts[6]),
            nativeBitRates = parseRates(parts[7]),
            dopOpenOk = parseRates(parts[8]),
            dopHeard = if (heard == UNKNOWN) emptySet() else parseRates(heard),
            dopHeardKnown = heard != UNKNOWN,
            nativeSettled = parts[10] == "1",
            dopSettled = parts[11] == "1",
            nativeVariants = parseVariants(parts[12]),
        )
    }

    fun isProbeKey(key: String?): Boolean =
        !key.isNullOrEmpty() && key.startsWith(PREFIX)

    private fun rates(values: Set<Int>): String =
        values.filter { it > 0 }.sorted().joinToString(",")

    private fun parseRates(text: String): Set<Int> =
        text.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }.toSet()

    private fun variants(values: Map<Int, UsbdacNativeVariant>): String =
        values.entries
            .filter { it.key > 0 }
            .sortedBy { it.key }
            .joinToString(";") { it.key.toString() + ":" + it.value.subslot + ":" + if (it.value.bigEndian) "1" else "0" }

    private fun parseVariants(text: String): Map<Int, UsbdacNativeVariant> {
        val out = LinkedHashMap<Int, UsbdacNativeVariant>()
        for (one in text.split(';')) {
            val parts = one.split(':')
            if (parts.size != 3) continue
            val bitRate = parts[0].trim().toIntOrNull() ?: continue
            val subslot = parts[1].trim().toIntOrNull() ?: continue
            if (bitRate <= 0 || subslot <= 0) continue
            out[bitRate] = UsbdacNativeVariant(subslot, parts[2].trim() == "1")
        }
        return out
    }
}

internal fun usbdacProbeIsVerdict(code: DacErrorCode): Boolean = when (code) {
    DacErrorCode.UNSUPPORTED,
    DacErrorCode.CLOCK_UNVERIFIED,
    DacErrorCode.IMPLICIT_FEEDBACK_UNSUPPORTED,
    DacErrorCode.PLATFORM_UNSUPPORTED,
    DacErrorCode.EXCLUSIVE_UNAVAILABLE,
    DacErrorCode.CONFIGURATION_UNAVAILABLE,
    DacErrorCode.CONFIGURATION_SELECTION_FAILED,
    DacErrorCode.CONFIGURATION_RESTORE_FAILED,
    DacErrorCode.VOLUME_UNAVAILABLE,
    DacErrorCode.INVALID_ARGUMENT,
    -> true

    else -> false
}

internal fun usbdacProbeFixedRate(record: UsbdacProbeRecord?): Int {
    val hit = record?.pcmRates.orEmpty()
    return if (hit.size == 1) hit.first() else 0
}

internal fun usbdacProbeMaxDepth(record: UsbdacProbeRecord?): Int = when {
    record == null -> 0
    record.pcm24.isNotEmpty() -> 24
    record.pcm16.isNotEmpty() -> 16
    else -> 0
}

internal fun usbdacProbeRawRates(record: UsbdacProbeRecord?): Set<Int> =
    record?.nativeBitRates.orEmpty()
        .filter { it > 0 }
        .map { it / NATIVE_WORD_DIVISOR }
        .toSet()

internal fun usbdacProbeDopCeiling(record: UsbdacProbeRecord?): Int? =
    record?.dopOpenOk.orEmpty().filter { it > 0 }.maxOrNull()

internal fun usbdacCapsFromProbe(
    record: UsbdacProbeRecord,
    fallbackPcmRates: Set<Int>,
    fallbackUacVersion: Int = 2,
    fallbackHasRawAlt: Boolean = false,
    fallbackDopMaxBitRate: Int? = null,
): UsbDacCaps {
    val measuredPcm = record.pcmRates + fallbackPcmRates
    val ceiling = usbdacProbeDopCeiling(record)
    return UsbDacCaps(
        pcmRates = measuredPcm.takeIf { it.isNotEmpty() },
        hasRawAlt = record.nativeBitRates.isNotEmpty() ||
            (!record.nativeSettled && fallbackHasRawAlt),
        rawRates = usbdacProbeRawRates(record),
        uacVersion = record.uacVersion.takeIf { it in 1..3 } ?: fallbackUacVersion,
        dopMaxBitRate = when {
            ceiling != null -> ceiling
            record.dopSettled -> 0
            else -> fallbackDopMaxBitRate
        },
    )
}

internal fun usbdacProbeDsdLabel(bitRate: Int): String = when (bitRate) {
    2_822_400 -> "DSD64"
    5_644_800 -> "DSD128"
    11_289_600 -> "DSD256"
    22_579_200 -> "DSD512"
    45_158_400 -> "DSD1024"
    else -> bitRate.toString()
}

internal fun usbdacProbePcmLabel(hz: Int): String {
    if (hz <= 0) return "0"
    val whole = hz / 1000
    val tenth = (hz % 1000) / 100
    return if (tenth == 0) "${whole}k" else "$whole.${tenth}k"
}

internal fun usbdacNativeVariantText(record: UsbdacProbeRecord): String =
    record.nativeVariants.entries
        .sortedBy { it.key }
        .joinToString("/") { usbdacProbeDsdLabel(it.key) + "@" + it.value.label }
        .ifEmpty { "-" }

internal fun usbdacProbeSummary(record: UsbdacProbeRecord, elapsedMs: Long, aborted: Boolean): String =
    record.display + " (" + record.key + ") UAC" + record.uacVersion +
        " " + elapsedMs + "ms" + if (aborted) " (超时收尾)" else "" +
        " pcm16=" + record.pcm16.size + " pcm24=" + record.pcm24.size +
        " native=" + record.nativeBitRates.sorted().joinToString("/") { usbdacProbeDsdLabel(it) }
            .ifEmpty { "-" } +
        " subslot=" + usbdacNativeVariantText(record) +
        " dop=" + record.dopOpenOk.sorted().joinToString("/") { usbdacProbeDsdLabel(it) }
            .ifEmpty { "-" } +
        " dopheard=" + (if (record.dopHeardKnown) record.dopHeard.size.toString() else "unknown")

internal fun usbdacProbeReport(
    record: UsbdacProbeRecord,
    steps: List<UsbdacProbeStep>,
    elapsedMs: Long,
    aborted: Boolean,
    stamp: String,
): String = buildString {
    appendLine("AnnieMusic USB 独占自动探测")
    appendLine("时间 $stamp")
    appendLine("设备 ${record.display} (${record.key}) UAC${record.uacVersion}")
    appendLine("经过 ${elapsedMs}ms aborted=$aborted")
    appendLine()
    for (step in steps) {
        appendLine(step.label + " " + (if (step.ok) "ok" else "fail") + " " + step.detail)
    }
    appendLine()
    appendLine("pcm16 " + record.pcm16.sorted().joinToString(",") { usbdacProbePcmLabel(it) }.ifEmpty { "-" })
    appendLine("pcm24 " + record.pcm24.sorted().joinToString(",") { usbdacProbePcmLabel(it) }.ifEmpty { "-" })
    appendLine(
        "native " + record.nativeBitRates.sorted().joinToString(",") { usbdacProbeDsdLabel(it) }
            .ifEmpty { "-" } + " settled=" + record.nativeSettled,
    )
    appendLine("native_subslot " + usbdacNativeVariantText(record))
    appendLine(
        "dop_open_ok " + record.dopOpenOk.sorted().joinToString(",") { usbdacProbeDsdLabel(it) }
            .ifEmpty { "-" } + " settled=" + record.dopSettled,
    )
    appendLine(
        "dop_heard " + if (record.dopHeardKnown) {
            record.dopHeard.sorted().joinToString(",") { usbdacProbeDsdLabel(it) }.ifEmpty { "-" }
        } else {
            "unknown"
        },
    )
    append("汇总 ").append(usbdacProbeSummary(record, elapsedMs, aborted)).appendLine()
}

internal data class UsbdacProbeHint(
    val declaredPcmRates: Set<Int> = emptySet(),
    val rawAltPresent: Boolean = true,
    val descriptorKnown: Boolean = false,
)

internal fun usbdacProbeRates(hint: UsbdacProbeHint): List<Int> {
    val all = UsbdacProbeMatrix.pcmRates
    if (!hint.descriptorKnown) return all
    val declared = hint.declaredPcmRates.filter { it in all }
    if (declared.isEmpty()) return all
    val first = all.indexOf(declared.min())
    val last = all.indexOf(declared.max())
    val lo = (first - 1).coerceAtLeast(0)
    val hi = (last + 1).coerceAtMost(all.size - 1)
    return all.subList(lo, hi + 1).toList()
}

internal fun usbdacProbeWantsNative(hint: UsbdacProbeHint): Boolean =
    !(hint.descriptorKnown && !hint.rawAltPresent)

internal class UsbdacAutoProber(private val factory: UsbdacOutputFactory) {

    data class Round(
        val record: UsbdacProbeRecord,
        val steps: List<UsbdacProbeStep>,
        val elapsedMs: Long,
        val aborted: Boolean,
    )

    fun run(
        vid: Int,
        pid: Int,
        uacVersion: Int,
        hint: UsbdacProbeHint = UsbdacProbeHint(),
    ): Round {
        val startedNs = java.lang.System.nanoTime()
        val rates = usbdacProbeRates(hint)
        val steps = ArrayList<UsbdacProbeStep>(rates.size * 2 + 12)
        val pcm16 = LinkedHashSet<Int>()
        val pcm24 = LinkedHashSet<Int>()
        val native = LinkedHashSet<Int>()
        val dop = LinkedHashSet<Int>()
        val nativeVariants = LinkedHashMap<Int, UsbdacNativeVariant>()
        var nativeTransient = false
        var dopTransient = false
        var aborted = false

        fun elapsed(): Long = (java.lang.System.nanoTime() - startedNs) / 1_000_000L

        fun over(): Boolean = elapsed() > UsbdacProbeMatrix.deadlineMs

        for (rate in rates) {
            if (over()) {
                aborted = true
                break
            }
            val step = probe(stepLabel("pcm16", rate), pcmRequest(rate, 16), null, StreamEncoding.PCM)
            steps.add(step)
            if (step.ok) pcm16.add(rate)
        }
        if (!aborted) {
            val deep = (rates.filter { it in pcm16 } + UsbdacProbeMatrix.commonRates)
                .distinct()
            for (rate in deep) {
                if (over()) {
                    aborted = true
                    break
                }
                val step = probe(stepLabel("pcm24", rate), pcmRequest(rate, 24), null, StreamEncoding.PCM)
                steps.add(step)
                if (step.ok) pcm24.add(rate)
            }
        }
        if (!aborted && usbdacProbeWantsNative(hint)) {
            val variants = nativeVariantOrder()
            var locked: UsbdacNativeVariant? = null
            for (bitRate in UsbdacProbeMatrix.nativeBitRates) {
                if (over()) {
                    aborted = true
                    break
                }
                val order = buildList {
                    locked?.let { add(it) }
                    for (variant in variants) if (variant != locked) add(variant)
                }
                var hit: UsbdacNativeVariant? = null
                for (variant in order) {
                    if (over()) {
                        aborted = true
                        break
                    }
                    val step = probe(
                        label = stepLabel("native", bitRate) + "/" + variant.label,
                        request = StreamRequest.dsdNative(
                            dsdBitRate = bitRate,
                            channels = UsbdacProbeMatrix.channels,
                            ratePolicy = RatePolicy.EXACT,
                        ),
                        dsd = variant,
                        expected = StreamEncoding.DSD_NATIVE,
                        dopConfirmed = false,
                    )
                    steps.add(step)
                    if (step.transient) nativeTransient = true
                    if (step.ok) {
                        hit = variant
                        break
                    }
                }
                if (hit != null) {
                    native.add(bitRate)
                    nativeVariants[bitRate] = hit
                    locked = hit
                }
                if (aborted) break
            }
        }
        if (!aborted) {
            for (bitRate in UsbdacProbeMatrix.dopBitRates) {
                if (over()) {
                    aborted = true
                    break
                }
                val step = probe(
                    label = stepLabel("dop", bitRate),
                    request = StreamRequest.dop(
                        dsdBitRate = bitRate,
                        channels = UsbdacProbeMatrix.channels,
                        ratePolicy = RatePolicy.EXACT,
                    ),
                    dsd = null,
                    expected = StreamEncoding.DOP,
                    dopConfirmed = true,
                )
                steps.add(step)
                if (step.transient) dopTransient = true
                if (step.ok) dop.add(bitRate)
            }
        }

        val record = UsbdacProbeRecord(
            vid = vid,
            pid = pid,
            probedAt = System.currentTimeMillis(),
            uacVersion = uacVersion,
            pcm16 = pcm16,
            pcm24 = pcm24,
            nativeBitRates = native,
            dopOpenOk = dop,
            nativeSettled = !aborted && !nativeTransient,
            dopSettled = !aborted && !dopTransient,
            nativeVariants = nativeVariants,
        )
        return Round(record, steps, elapsed(), aborted)
    }

    private fun nativeVariantOrder(): List<UsbdacNativeVariant> {
        val hinted = runCatching {
            val raw = factory.rawDescriptors()
                ?: return@runCatching emptyList()
            com.annieplayer.annie_music.kt.core.audio.usb.UsbAudioDescriptor.parse(raw)
                .alts
                .filter { it.raw && it.subslotBytes in USBDAC_NATIVE_SUBSLOTS }
                .map { it.subslotBytes }
        }.getOrDefault(emptyList())
        val order = LinkedHashSet<UsbdacNativeVariant>()
        for (subslot in hinted) order.add(UsbdacNativeVariant(subslot, true))
        for (subslot in USBDAC_NATIVE_ORDER) order.add(UsbdacNativeVariant(subslot, true))
        return order.toList()
    }

    private fun stepLabel(phase: String, hz: Int): String =
        phase + " " + if (phase.startsWith("pcm")) {
            usbdacProbePcmLabel(hz)
        } else {
            usbdacProbeDsdLabel(hz)
        }

    private fun pcmRequest(rate: Int, depth: Int): StreamRequest = StreamRequest.pcm(
        sampleRate = rate,
        channels = UsbdacProbeMatrix.channels,
        bitDepth = depth,
        ratePolicy = RatePolicy.EXACT,
    )

    private fun probe(
        label: String,
        request: StreamRequest,
        dsd: UsbdacNativeVariant?,
        expected: StreamEncoding?,
        dopConfirmed: Boolean = false,
    ): UsbdacProbeStep {
        var opened: SelectedOutput? = null
        return try {
            AudioSelfAction.mark()
            val policy = usbdacPolicy(
                takeOverDac = true,
                allowConversion = false,
                allowFixedVolume = true,
                forceDirect = true,
                dopConfirmed = dopConfirmed,
                dsdSubslot = dsd?.subslot,
                dsdBigEndian = dsd?.bigEndian,
            )
            val output = factory.openDirect(request, policy)
            opened = output
            val wire = output.format
            val detail = wire.encoding.name + "@" + wire.sampleRate + "/" + wire.validBits + "b/" +
                wire.subslotBytes + "B"
            if (expected != null && wire.encoding != expected) {
                UsbdacProbeStep(label, false, "降级成 " + wire.encoding.name, false)
            } else {
                UsbdacProbeStep(label, true, detail, false)
            }
        } catch (e: DacException) {
            UsbdacProbeStep(label, false, e.code.name, !usbdacProbeIsVerdict(e.code))
        } catch (e: Throwable) {
            UsbdacProbeStep(
                label,
                false,
                e::class.java.simpleName + (e.message?.let { " " + it } ?: ""),
                false,
            )
        } finally {
            runCatching { opened?.close() }
            AudioSelfAction.mark()
        }
    }
}

private val USBDAC_NATIVE_ORDER: List<Int> = listOf(4, 8, 2, 1)

private val USBDAC_NATIVE_SUBSLOTS: Set<Int> = USBDAC_NATIVE_ORDER.toSet()

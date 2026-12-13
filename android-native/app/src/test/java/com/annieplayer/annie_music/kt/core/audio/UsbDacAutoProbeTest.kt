package com.annieplayer.annie_music.kt.core.audio

import com.annieplayer.annie_music.kt.core.audio.dsd.DsdTransport
import com.annieplayer.annie_music.kt.core.audio.dsd.UsbDacCaps
import com.annieplayer.annie_music.kt.core.audio.dsd.resolveUsbDsdTransport
import dev.usbdac.DacErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbDacAutoProbeTest {

    private fun record(
        pcm16: Set<Int> = emptySet(),
        pcm24: Set<Int> = emptySet(),
        native: Set<Int> = emptySet(),
        dop: Set<Int> = emptySet(),
        heard: Set<Int> = emptySet(),
        heardKnown: Boolean = false,
        nativeSettled: Boolean = true,
        dopSettled: Boolean = true,
        uac: Int = 2,
        variants: Map<Int, UsbdacNativeVariant> = emptyMap(),
    ) = UsbdacProbeRecord(
        vid = 0x2972,
        pid = 0x0062,
        probedAt = 1_767_000_000_000L,
        uacVersion = uac,
        pcm16 = pcm16,
        pcm24 = pcm24,
        nativeBitRates = native,
        dopOpenOk = dop,
        dopHeard = heard,
        dopHeardKnown = heardKnown,
        nativeSettled = nativeSettled,
        dopSettled = dopSettled,
        nativeVariants = variants,
    )

    private fun caps(
        record: UsbdacProbeRecord,
        pcm: Set<Int> = emptySet(),
        uac: Int = 2,
    ) = usbdacCapsFromProbe(record, pcm, uac)

    @Test
    fun record_key_is_the_decimal_pair_the_caps_store_uses() {
        assertEquals("10610:98", record().key)
        assertEquals("2972:62", record().display)
    }

    @Test
    fun persistence_round_trips_every_field() {
        val source = record(
            pcm16 = setOf(44_100, 48_000),
            pcm24 = setOf(48_000, 96_000),
            native = setOf(2_822_400, 5_644_800, 11_289_600),
            dop = setOf(2_822_400),
            heard = setOf(2_822_400),
            heardKnown = true,
            nativeSettled = true,
            dopSettled = false,
            uac = 1,
            variants = mapOf(
                2_822_400 to UsbdacNativeVariant(4, true),
                5_644_800 to UsbdacNativeVariant(8, true),
                11_289_600 to UsbdacNativeVariant(2, false),
            ),
        )
        val decoded = UsbdacProbeCodec.decode(UsbdacProbeCodec.encode(source))
        assertEquals(source, decoded)
        assertEquals(UsbdacNativeVariant(8, true), decoded?.nativeVariants?.get(5_644_800))
    }

    @Test
    fun persistence_rejects_a_record_written_by_the_previous_format() {
        val v1 = "v1|10610|98|1767000000000|2|44100|44100|2822400|2822400|-|1|1"
        assertNull(UsbdacProbeCodec.decode(v1))
    }

    @Test
    fun persistence_keeps_dop_heard_unknown_by_default() {
        val decoded = UsbdacProbeCodec.decode(UsbdacProbeCodec.encode(record(dop = setOf(2_822_400))))
        assertNotNull(decoded)
        assertFalse(decoded!!.dopHeardKnown)
        assertTrue(decoded.dopHeard.isEmpty())
    }

    @Test
    fun persistence_rejects_anything_it_did_not_write() {
        assertNull(UsbdacProbeCodec.decode(null))
        assertNull(UsbdacProbeCodec.decode(""))
        assertNull(UsbdacProbeCodec.decode("v2|1|2|3|4|||||||"))
        assertNull(UsbdacProbeCodec.decode("v1|1|2"))
        assertNull(UsbdacProbeCodec.decode("v2|x|2|3|4|||||||||"))
        assertNotNull(UsbdacProbeCodec.decode(UsbdacProbeCodec.encode(record())))
    }

    @Test
    fun probe_keys_are_recognisable() {
        assertTrue(UsbdacProbeCodec.isProbeKey("probe:2972:98"))
        assertFalse(UsbdacProbeCodec.isProbeKey("2972:98"))
        assertFalse(UsbdacProbeCodec.isProbeKey(""))
        assertFalse(UsbdacProbeCodec.isProbeKey(null))
    }

    @Test
    fun capability_verdicts_are_separated_from_contention() {
        assertTrue(usbdacProbeIsVerdict(DacErrorCode.UNSUPPORTED))
        assertTrue(usbdacProbeIsVerdict(DacErrorCode.CLOCK_UNVERIFIED))
        assertTrue(usbdacProbeIsVerdict(DacErrorCode.EXCLUSIVE_UNAVAILABLE))
        assertFalse(usbdacProbeIsVerdict(DacErrorCode.BUSY))
        assertFalse(usbdacProbeIsVerdict(DacErrorCode.CLAIM))
        assertFalse(usbdacProbeIsVerdict(DacErrorCode.PERMISSION_DENIED))
        assertFalse(usbdacProbeIsVerdict(DacErrorCode.TRANSFER))
    }

    @Test
    fun probe_rates_shrink_to_the_declared_window_with_one_step_margin() {
        val declared48 = usbdacProbeRates(
            UsbdacProbeHint(
                declaredPcmRates = setOf(48_000),
                rawAltPresent = false,
                descriptorKnown = true,
            ),
        )
        assertEquals(listOf(44_100, 48_000, 88_200), declared48)

        val declared384 = usbdacProbeRates(
            UsbdacProbeHint(
                declaredPcmRates = setOf(44_100, 48_000, 88_200, 96_000, 192_000, 384_000),
                descriptorKnown = true,
            ),
        )
        assertEquals(listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000, 705_600), declared384)
    }

    @Test
    fun probe_rates_stay_full_when_the_descriptor_declares_nothing() {
        assertEquals(
            UsbdacProbeMatrix.pcmRates,
            usbdacProbeRates(UsbdacProbeHint(declaredPcmRates = emptySet(), descriptorKnown = true)),
        )
        assertEquals(
            UsbdacProbeMatrix.pcmRates,
            usbdacProbeRates(UsbdacProbeHint(declaredPcmRates = setOf(48_000), descriptorKnown = false)),
        )
    }

    @Test
    fun native_probe_is_skipped_only_when_the_descriptor_proves_there_is_no_raw_alt() {
        assertFalse(
            usbdacProbeWantsNative(
                UsbdacProbeHint(rawAltPresent = false, descriptorKnown = true),
            ),
        )
        assertTrue(
            usbdacProbeWantsNative(
                UsbdacProbeHint(rawAltPresent = false, descriptorKnown = false),
            ),
        )
        assertTrue(
            usbdacProbeWantsNative(
                UsbdacProbeHint(rawAltPresent = true, descriptorKnown = true),
            ),
        )
    }

    @Test
    fun fixed_rate_only_when_exactly_one_pcm_rate_opened() {        assertEquals(48_000, usbdacProbeFixedRate(record(pcm16 = setOf(48_000))))
        assertEquals(48_000, usbdacProbeFixedRate(record(pcm16 = setOf(48_000), pcm24 = setOf(48_000))))
        assertEquals(0, usbdacProbeFixedRate(record(pcm16 = setOf(44_100, 48_000))))
        assertEquals(0, usbdacProbeFixedRate(record()))
        assertEquals(0, usbdacProbeFixedRate(null))
    }

    @Test
    fun dop_is_not_killed_by_a_contended_probe_round() {
        val contended = usbdacCapsFromProbe(
            record = record(dop = emptySet(), dopSettled = false),
            fallbackPcmRates = setOf(176_400),
            fallbackUacVersion = 2,
            fallbackHasRawAlt = true,
            fallbackDopMaxBitRate = 11_289_600,
        )
        assertEquals(11_289_600, contended.dopMaxBitRate)

        val settled = usbdacCapsFromProbe(
            record = record(dop = emptySet(), dopSettled = true),
            fallbackPcmRates = setOf(176_400),
            fallbackUacVersion = 2,
            fallbackHasRawAlt = true,
            fallbackDopMaxBitRate = 11_289_600,
        )
        assertEquals(0, settled.dopMaxBitRate)

        val unknownBoth = usbdacCapsFromProbe(
            record = record(dop = emptySet(), dopSettled = false),
            fallbackPcmRates = setOf(176_400),
            fallbackUacVersion = 2,
            fallbackHasRawAlt = true,
            fallbackDopMaxBitRate = null,
        )
        assertNull(unknownBoth.dopMaxBitRate)
    }

    @Test
    fun raw_alt_falls_back_when_the_native_phase_was_contended() {
        val contended = usbdacCapsFromProbe(
            record = record(native = emptySet(), nativeSettled = false),
            fallbackPcmRates = setOf(48_000),
            fallbackUacVersion = 1,
            fallbackHasRawAlt = true,
        )
        assertTrue(contended.hasRawAlt)

        val settled = usbdacCapsFromProbe(
            record = record(native = emptySet(), nativeSettled = true),
            fallbackPcmRates = setOf(48_000),
            fallbackUacVersion = 1,
            fallbackHasRawAlt = true,
        )
        assertFalse(settled.hasRawAlt)
    }

    @Test
    fun max_depth_prefers_24_then_16() {
        assertEquals(24, usbdacProbeMaxDepth(record(pcm16 = setOf(48_000), pcm24 = setOf(48_000))))
        assertEquals(16, usbdacProbeMaxDepth(record(pcm16 = setOf(48_000))))
        assertEquals(0, usbdacProbeMaxDepth(record()))
        assertEquals(0, usbdacProbeMaxDepth(null))
    }

    @Test
    fun native_hits_become_word_rates() {
        val measured = record(native = setOf(2_822_400, 5_644_800, 11_289_600))
        assertEquals(setOf(88_200, 176_400, 352_800), usbdacProbeRawRates(measured))
        assertTrue(usbdacProbeRawRates(record()).isEmpty())
        assertTrue(usbdacProbeRawRates(null).isEmpty())
    }

    @Test
    fun dop_ceiling_is_the_highest_tier_that_opened() {
        assertEquals(5_644_800, usbdacProbeDopCeiling(record(dop = setOf(2_822_400, 5_644_800))))
        assertEquals(2_822_400, usbdacProbeDopCeiling(record(dop = setOf(2_822_400))))
        assertNull(usbdacProbeDopCeiling(record()))
        assertNull(usbdacProbeDopCeiling(null))
    }

    @Test
    fun caps_take_the_measured_native_tiers() {
        val measured = record(
            pcm16 = setOf(44_100, 48_000, 96_000),
            pcm24 = setOf(48_000),
            native = setOf(2_822_400, 5_644_800, 11_289_600),
        )
        val caps = caps(measured, pcm = setOf(44_100))
        assertTrue(caps.hasRawAlt)
        assertEquals(setOf(88_200, 176_400, 352_800), caps.rawRates)
        assertEquals(setOf(44_100, 48_000, 96_000), caps.pcmRates)
    }

    @Test
    fun caps_never_mix_library_native_data_into_a_measured_round() {
        val empty = caps(record(native = emptySet(), nativeSettled = true))
        assertFalse(empty.hasRawAlt)
        assertTrue(empty.rawRates.isEmpty())

        val contended = caps(record(native = emptySet(), nativeSettled = false))
        assertFalse(contended.hasRawAlt)
        assertTrue(contended.rawRates.isEmpty())
    }

    @Test
    fun caps_keep_a_measured_native_hit_even_when_the_round_was_contended() {
        val caps = caps(record(native = setOf(2_822_400), nativeSettled = false))
        assertTrue(caps.hasRawAlt)
        assertEquals(setOf(88_200), caps.rawRates)
    }

    @Test
    fun caps_take_the_measured_dop_ceiling_over_the_library_one() {
        val opened = caps(record(dop = setOf(2_822_400, 5_644_800), dopSettled = true))
        assertEquals(5_644_800, opened.dopMaxBitRate)

        val none = caps(record(dop = emptySet(), dopSettled = true))
        assertEquals(0, none.dopMaxBitRate)
    }

    @Test
    fun caps_fall_back_to_the_uac_version_when_the_round_could_not_read_it() {
        val caps = caps(record(uac = 0), uac = 1)
        assertEquals(1, caps.uacVersion)
    }

    @Test
    fun caps_report_no_pcm_opinion_when_nothing_was_measured() {
        assertNull(caps(record()).pcmRates)
    }

    @Test
    fun measured_native_tiers_drive_the_dsd_decision() {
        val measured = record(
            pcm16 = setOf(44_100, 48_000, 176_400, 352_800),
            pcm24 = setOf(44_100, 48_000),
            native = setOf(2_822_400, 5_644_800, 11_289_600),
            dop = setOf(2_822_400, 5_644_800),
        )
        val caps = caps(measured)
        assertEquals(
            DsdTransport.native,
            resolveUsbDsdTransport(DsdTransport.native, DsdLevel.dsd64, caps).transport,
        )
        assertEquals(
            DsdTransport.native,
            resolveUsbDsdTransport(DsdTransport.native, DsdLevel.dsd256, caps).transport,
        )
        assertEquals(
            DsdTransport.pcm,
            resolveUsbDsdTransport(DsdTransport.native, DsdLevel.dsd512, caps).transport,
        )
    }

    @Test
    fun measured_dop_veto_keeps_dop_out_of_the_chain() {
        val caps = caps(
            record(
                pcm16 = setOf(44_100, 48_000, 176_400, 352_800),
                native = setOf(2_822_400),
                dop = emptySet(),
                dopSettled = true,
            ),
        )
        assertEquals(
            DsdTransport.native,
            resolveUsbDsdTransport(DsdTransport.dop, DsdLevel.dsd64, caps).transport,
        )
        assertEquals(
            DsdTransport.pcm,
            resolveUsbDsdTransport(DsdTransport.dop, DsdLevel.dsd128, caps).transport,
        )
    }

    @Test
    fun labels_read_like_the_rates_they_name() {
        assertEquals("44.1k", usbdacProbePcmLabel(44_100))
        assertEquals("48k", usbdacProbePcmLabel(48_000))
        assertEquals("88.2k", usbdacProbePcmLabel(88_200))
        assertEquals("176.4k", usbdacProbePcmLabel(176_400))
        assertEquals("352.8k", usbdacProbePcmLabel(352_800))
        assertEquals("705.6k", usbdacProbePcmLabel(705_600))
        assertEquals("0", usbdacProbePcmLabel(0))
        assertEquals("DSD64", usbdacProbeDsdLabel(2_822_400))
        assertEquals("DSD512", usbdacProbeDsdLabel(22_579_200))
    }

    @Test
    fun summary_names_what_was_measured_and_keeps_dop_heard_unknown() {
        val line = usbdacProbeSummary(
            record(
                pcm16 = setOf(44_100, 48_000),
                pcm24 = setOf(48_000),
                native = setOf(2_822_400, 5_644_800, 11_289_600),
                dop = setOf(2_822_400, 5_644_800),
            ),
            4_820L,
            false,
        )
        assertTrue(line.contains("2972:62"))
        assertTrue(line.contains("10610:98"))
        assertTrue(line.contains("4820ms"))
        assertTrue(line.contains("pcm16=2"))
        assertTrue(line.contains("pcm24=1"))
        assertTrue(line.contains("DSD256"))
        assertTrue(line.contains("dopheard=unknown"))
        assertFalse(line.contains("不支持"))
    }

    @Test
    fun report_contains_every_step_and_both_dop_fields() {
        val text = usbdacProbeReport(
            record = record(
                pcm16 = setOf(48_000),
                native = setOf(2_822_400),
                dop = setOf(2_822_400),
            ),
            steps = listOf(
                UsbdacProbeStep("pcm16 48k", true, "PCM@48000/16b/2B", false),
                UsbdacProbeStep("native DSD64", true, "DSD_NATIVE@88200/32b/4B", false),
                UsbdacProbeStep("dop DSD128", false, "UNSUPPORTED", false),
            ),
            elapsedMs = 1_234L,
            aborted = false,
            stamp = "2026-12-05 21:40:00",
        )
        assertTrue(text.contains("pcm16 48k ok PCM@48000/16b/2B"))
        assertTrue(text.contains("dop DSD128 fail UNSUPPORTED"))
        assertTrue(text.contains("dop_open_ok DSD64"))
        assertTrue(text.contains("dop_heard unknown"))
        assertTrue(text.contains("aborted=false"))
    }

    @Test
    fun caps_type_is_the_one_the_decision_layer_takes() {
        val caps: UsbDacCaps = caps(record(native = setOf(2_822_400)), pcm = setOf(176_400))
        assertEquals(setOf(176_400), caps.pcmRates)
        assertTrue(caps.hasRawAlt)
    }

    @Test
    fun native_subslot_is_readable_in_the_summary() {
        val line = usbdacProbeSummary(
            record(
                native = setOf(2_822_400, 5_644_800),
                variants = mapOf(
                    2_822_400 to UsbdacNativeVariant(4, true),
                    5_644_800 to UsbdacNativeVariant(8, false),
                ),
            ),
            900L,
            false,
        )
        assertTrue(line.contains("DSD64@4Bbe"))
        assertTrue(line.contains("DSD128@8Ble"))
    }
}

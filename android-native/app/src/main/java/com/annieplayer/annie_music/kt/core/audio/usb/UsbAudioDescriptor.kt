package com.annieplayer.annie_music.kt.core.audio.usb

import com.annieplayer.annie_music.kt.core.audio.dsd.NATIVE_WORD_DIVISOR

internal data class UsbPcmAlt(
    val altSetting: Int,
    val rates: List<Int>,
    val subslotBytes: Int,
    val validBits: Int,
    val raw: Boolean,
)

internal data class UsbAudioCaps(
    val uacVersion: Int,
    val alts: List<UsbPcmAlt>,
) {
    val pcmRates: List<Int> get() = alts.filter { !it.raw }.flatMap { it.rates }.distinct()
    val rawAlt: Boolean get() = alts.any { it.raw }
    val maxDepth: Int
        get() = alts.filter { !it.raw }.map { it.validBits }.filter { it in 16..24 }.maxOrNull() ?: 0

    val rawWordRates: List<Int>
        get() = alts.filter { it.raw }
            .flatMap { it.rates }
            .map { if (it >= DSD_BIT_RATE_FLOOR) it / NATIVE_WORD_DIVISOR else it }
            .distinct()
}

internal object UsbAudioDescriptor {

    fun parse(raw: ByteArray): UsbAudioCaps {
        val uac2 = audioClassVersion(raw) >= 2
        val alts = LinkedHashMap<Int, UsbPcmAlt>()
        var i = 0
        var iface = -1
        var alt = -1
        var streaming = false
        var rawFormat = false
        while (i + 1 < raw.size) {
            val len = raw[i].toInt() and 0xFF
            val type = raw[i + 1].toInt() and 0xFF
            if (len < 2 || i + len > raw.size) break
            if (type == TYPE_INTERFACE && len >= 7) {
                iface = raw[i + 2].toInt() and 0xFF
                alt = raw[i + 3].toInt() and 0xFF
                streaming = (raw[i + 5].toInt() and 0xFF) == CLASS_AUDIO &&
                    (raw[i + 6].toInt() and 0xFF) == SUBClass_STREAMING
                rawFormat = false
            } else if (type == TYPE_CS_INTERFACE && len >= 3 && streaming) {
                when (raw[i + 2].toInt() and 0xFF) {
                    SUBTYPE_AS_GENERAL -> {
                        rawFormat = asGeneralIsRaw(raw, i, len, uac2)
                        if (rawFormat) {
                            val key = (iface shl 8) or alt
                            val prev = alts[key]
                            alts[key] = UsbPcmAlt(
                                altSetting = alt,
                                rates = prev?.rates ?: emptyList(),
                                subslotBytes = prev?.subslotBytes ?: 0,
                                validBits = prev?.validBits ?: 0,
                                raw = true,
                            )
                        }
                    }
                    SUBTYPE_FORMAT_TYPE_I -> {
                        val one = if (uac2) formatTypeUac2(raw, i, len) else formatTypeUac1(raw, i, len)
                        if (one != null) {
                            val key = (iface shl 8) or alt
                            val prev = alts[key]
                            alts[key] = UsbPcmAlt(
                                altSetting = alt,
                                rates = ((prev?.rates ?: emptyList()) + one.rates).distinct(),
                                subslotBytes = maxOf(prev?.subslotBytes ?: 0, one.subslotBytes),
                                validBits = maxOf(prev?.validBits ?: 0, one.validBits),
                                raw = rawFormat || prev?.raw == true,
                            )
                        }
                    }
                }
            }
            i += len
        }
        return UsbAudioCaps(if (uac2) 2 else 1, alts.values.toList())
    }

    private fun asGeneralIsRaw(raw: ByteArray, at: Int, len: Int, uac2: Boolean): Boolean {
        if (uac2) {
            if (len < 10) return false
            val formats = (raw[at + 6].toInt() and 0xFF) or
                ((raw[at + 7].toInt() and 0xFF) shl 8) or
                ((raw[at + 8].toInt() and 0xFF) shl 16) or
                ((raw[at + 9].toInt() and 0xFF) shl 24)
            return formats and 0x80000000.toInt() != 0
        }
        if (len < 7) return false
        val tag = (raw[at + 5].toInt() and 0xFF) or ((raw[at + 6].toInt() and 0xFF) shl 8)
        return tag == 0
    }

    private fun formatTypeUac1(raw: ByteArray, at: Int, len: Int): UsbPcmAlt? {
        if (len < 7) return null
        val rates = if (len >= 8) sampleRates(raw, at + 8, raw[at + 7].toInt() and 0xFF, len - 8) else emptyList()
        return UsbPcmAlt(
            altSetting = 0,
            rates = rates,
            subslotBytes = raw[at + 5].toInt() and 0xFF,
            validBits = raw[at + 6].toInt() and 0xFF,
            raw = false,
        )
    }

    private fun formatTypeUac2(raw: ByteArray, at: Int, len: Int): UsbPcmAlt? {
        if (len < 6) return null
        val rates = if (len >= 7) sampleRates(raw, at + 7, raw[at + 6].toInt() and 0xFF, len - 7) else emptyList()
        return UsbPcmAlt(
            altSetting = 0,
            rates = rates,
            subslotBytes = raw[at + 4].toInt() and 0xFF,
            validBits = raw[at + 5].toInt() and 0xFF,
            raw = false,
        )
    }

    private fun sampleRates(raw: ByteArray, at: Int, count: Int, available: Int): List<Int> {
        val usable = minOf(count, available / 3)
        if (usable <= 0) return emptyList()
        val out = ArrayList<Int>(usable)
        for (n in 0 until usable) {
            val o = at + n * 3
            if (o + 2 >= raw.size) break
            val hz = (raw[o].toInt() and 0xFF) or
                ((raw[o + 1].toInt() and 0xFF) shl 8) or
                ((raw[o + 2].toInt() and 0xFF) shl 16)
            if (hz > 0) out.add(hz)
        }
        return out
    }

    private fun audioClassVersion(raw: ByteArray): Int {
        var i = 0
        while (i + 4 < raw.size) {
            val len = raw[i].toInt() and 0xFF
            if (len < 2 || i + len > raw.size) break
            val type = raw[i + 1].toInt() and 0xFF
            val subtype = raw[i + 2].toInt() and 0xFF
            if (type == TYPE_CS_INTERFACE && subtype == SUBTYPE_HEADER && len >= 5) {
                val bcd = (raw[i + 3].toInt() and 0xFF) or ((raw[i + 4].toInt() and 0xFF) shl 8)
                return if (bcd >= 0x0200) 2 else 1
            }
            i += len
        }
        return 1
    }

    private const val TYPE_INTERFACE = 0x04
    private const val TYPE_CS_INTERFACE = 0x24
    private const val CLASS_AUDIO = 0x01
    private const val SUBClass_STREAMING = 0x02
    private const val SUBTYPE_HEADER = 0x01
    private const val SUBTYPE_AS_GENERAL = 0x01
    private const val SUBTYPE_FORMAT_TYPE_I = 0x02
}

private const val DSD_BIT_RATE_FLOOR = 1_000_000

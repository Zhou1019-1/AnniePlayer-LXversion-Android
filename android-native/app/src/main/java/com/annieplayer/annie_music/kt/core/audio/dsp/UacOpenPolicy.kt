package com.annieplayer.annie_music.kt.core.audio.dsp

import com.annieplayer.annie_music.kt.core.audio.dsd.UsbDacCaps
import kotlin.math.abs

data class UacOpenRequest(
    val rate: Int,
    val channels: Int = 2,
    val raw: Boolean = false,
)

sealed interface UacOpenDecision {
    data class Play(val rate: Int, val resample: Boolean, val why: String) : UacOpenDecision

    data class Refuse(val why: String) : UacOpenDecision
}

object UacOpenPolicy {

    fun decide(caps: UsbDacCaps?, request: UacOpenRequest): UacOpenDecision {
        if (request.raw) {
            if (caps == null) {
                return UacOpenDecision.Play(request.rate, false, "还没读到设备能力，先试")
            }
            if (!caps.hasRawAlt) {
                return UacOpenDecision.Refuse("设备没有暴露 raw DSD 通道")
            }
            val rawRates = caps.rawRates
            if (rawRates.isNotEmpty() && request.rate !in rawRates) {
                return UacOpenDecision.Refuse(
                    "raw 通道不接受 ${request.rate} Hz（声明 ${rawRates.sorted()}）",
                )
            }
            return UacOpenDecision.Play(request.rate, false, "raw 通道接受这个率")
        }

        if (caps == null) {
            return UacOpenDecision.Play(request.rate, false, "还没读到设备能力，先试")
        }
        val pcmRates = caps.pcmRates
        if (pcmRates.isNullOrEmpty()) {
            return UacOpenDecision.Play(request.rate, false, "设备没声明采样率，先试")
        }
        if (request.rate in pcmRates) {
            return UacOpenDecision.Play(request.rate, false, "设备声明了这个率")
        }
        if (caps.uacVersion <= 1) {
            val fixed = pcmRates.minByOrNull { abs(it - request.rate) } ?: request.rate
            return UacOpenDecision.Play(
                fixed,
                true,
                "UAC1 没有可编程时钟源，只能跑 ${pcmRates.sorted()}；改成 $fixed Hz 并重采样",
            )
        }
        return UacOpenDecision.Play(
            request.rate,
            false,
            "UAC2 有时钟源，可以在设备上把率设成 ${request.rate} Hz",
        )
    }
}

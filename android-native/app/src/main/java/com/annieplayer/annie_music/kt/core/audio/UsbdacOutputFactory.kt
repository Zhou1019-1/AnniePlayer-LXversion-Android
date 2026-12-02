package com.annieplayer.annie_music.kt.core.audio

import android.content.Context
import dev.usbdac.DacDeviceInfo
import dev.usbdac.OutputChange
import dev.usbdac.OutputDecision
import dev.usbdac.OutputKind
import dev.usbdac.OutputPolicy
import dev.usbdac.OutputSelector
import dev.usbdac.SelectedOutput
import dev.usbdac.StreamRequest
import dev.usbdac.UsbDac
import kotlinx.coroutines.flow.Flow

internal sealed interface UsbdacOpen {
    data class Opened(val port: OutputPort) : UsbdacOpen

    data object NotApplicable : UsbdacOpen

    data class Failed(val code: String, val detail: String) : UsbdacOpen

    val reasonLine: String
        get() = when (this) {
            is Opened -> "usbdac: opened"
            NotApplicable -> "usbdac: not applicable"
            is Failed -> "usbdac: $code $detail"
        }
}

internal object UsbdacNotes {
    @Volatile
    var lastOpenNote: String = ""

    @Volatile
    var lastFailure: String = ""
}

internal class UsbdacOutputFactory(private val context: Context) {

    private fun selector(policy: OutputPolicy): OutputSelector = OutputSelector(context, policy)

    fun probe(request: StreamRequest, policy: OutputPolicy): OutputDecision =
        selector(policy).select(request)

    fun openDirect(request: StreamRequest, policy: OutputPolicy): SelectedOutput? {
        val selected = selector(policy).open(request)
        if (selected.decision.kind != OutputKind.DIRECT_USB) {
            selected.close()
            UsbdacNotes.lastFailure = "chose ${selected.decision.kind}: ${selected.decision.reason}"
            return null
        }
        return selected
    }

    fun port(
        selected: SelectedOutput,
        onFailure: (String) -> Unit = {},
        packing: com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing =
            com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.PCM,
    ): UsbdacPort = UsbdacPort(
        output = selected,
        counterRateHz = selected.format.counterRateHz,
        path = usbdacSinkKind(selected.decision.kind),
        onFailure = onFailure,
        dacVolume = selected.volume,
        packing = packing,
    )

    fun changes(policy: OutputPolicy): Flow<OutputChange> = selector(policy).changes

    fun attached(): List<DacDeviceInfo> = UsbDac.attachedDacs(context)

    fun hasPermission(device: DacDeviceInfo): Boolean = UsbDac.hasPermission(context, device)

    fun requestPermission(device: DacDeviceInfo, onResult: (Boolean) -> Unit) {
        UsbDac.requestPermission(context, device, onResult)
    }

    fun notice(decision: OutputDecision): String = when {
        decision.kind == OutputKind.DIRECT_USB -> decision.reason
        decision.needsUsbPermission != null -> "USB DAC 已连接，但还没有授予本应用访问权限"
        else -> decision.reason
    }
}

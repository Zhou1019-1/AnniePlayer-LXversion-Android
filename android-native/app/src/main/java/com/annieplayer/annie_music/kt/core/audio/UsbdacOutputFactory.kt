package com.annieplayer.annie_music.kt.core.audio

import android.content.Context
import dev.usbdac.DacConfig
import dev.usbdac.DacDeviceInfo
import dev.usbdac.DacErrorCode
import dev.usbdac.DacException
import dev.usbdac.OutputDecision
import dev.usbdac.OutputKind
import dev.usbdac.OutputPolicy
import dev.usbdac.OutputSelector
import dev.usbdac.SelectedOutput
import dev.usbdac.StreamRequest
import dev.usbdac.UsbDac

internal sealed interface UsbdacOpen {
    data class Opened(val port: OutputPort) : UsbdacOpen

    data object NotApplicable : UsbdacOpen

    data class Failed(
        val code: String,
        val detail: String,
        val reason: DowngradeReason = DowngradeReason.UsbdacUnavailable,
        val transient: Boolean = false,
    ) : UsbdacOpen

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

    @Volatile
    var lastVolumeNote: String = ""
}

internal class UsbdacOutputFactory(private val context: Context) {

    @Synchronized
    fun openDirect(request: StreamRequest, policy: OutputPolicy): SelectedOutput {
        val attached = UsbDac.attachedDacs(context)
        if (attached.isEmpty()) {
            throw DacException(DacErrorCode.OPEN_FAILED, "没有 USB 音频设备")
        }
        if (attached.none { UsbDac.hasPermission(context, it) }) {
            throw DacException(DacErrorCode.PERMISSION_DENIED, "USB 音频设备未授权")
        }
        val selected = OutputSelector(context, policy).open(request)
        if (selected.decision.kind != OutputKind.DIRECT_USB) {
            runCatching { selected.close() }
            UsbdacNotes.lastFailure = "chose ${selected.decision.kind}: ${selected.decision.reason}"
            throw DacException(DacErrorCode.UNSUPPORTED, "未落在 USB 直连：${selected.decision.reason}")
        }
        return selected
    }

    fun port(
        selected: SelectedOutput,
        onFailure: (String) -> Unit = {},
        packing: com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing =
            com.annieplayer.annie_music.kt.core.audio.dsd.DsdUnpack.Packing.PCM,
        pcmEncoding: Int = 0,
        frameBytes: Int = 0,
    ): UsbdacPort = UsbdacPort(
        output = selected,
        counterRateHz = selected.format.counterRateHz,
        path = usbdacSinkKind(selected.decision.kind),
        onFailure = onFailure,
        note = { line ->
            com.annieplayer.annie_music.kt.core.diagnostics.RuntimeLog.record("usbdac", line)
        },
        dacVolume = selected.volume,
        packing = packing,
        frameBytes = if (frameBytes > 0) frameBytes else selected.format.bytesPerFrame,
        pcmEncoding = pcmEncoding,
    )

    fun probe(request: StreamRequest, policy: OutputPolicy): OutputDecision =
        OutputSelector(context, policy).select(request)

    @Synchronized
    fun capabilities(): dev.usbdac.DacCapabilities? {
        val device = UsbDac.attachedDacs(context).firstOrNull { UsbDac.hasPermission(context, it) }
            ?: return null
        val session = UsbDac.open(context, device, usbdacDacConfig(allowFixedVolume = true))
        return try {
            session.capabilities
        } finally {
            runCatching { session.close() }
        }
    }

    fun attached(): List<DacDeviceInfo> = UsbDac.attachedDacs(context)

    fun rawDescriptors(): ByteArray? {
        val info = UsbDac.attachedDacs(context).firstOrNull { UsbDac.hasPermission(context, it) }
            ?: return null
        val manager = context.getSystemService(android.hardware.usb.UsbManager::class.java)
            ?: return null
        val connection = runCatching { manager.openDevice(info.device) }.getOrNull() ?: return null
        return try {
            runCatching { connection.rawDescriptors }.getOrNull()
        } finally {
            runCatching { connection.close() }
        }
    }

    fun hasPermission(device: DacDeviceInfo): Boolean = UsbDac.hasPermission(context, device)

    fun requestPermission(device: DacDeviceInfo, onResult: (Boolean) -> Unit) {
        UsbDac.requestPermission(context, device, onResult)
    }
}

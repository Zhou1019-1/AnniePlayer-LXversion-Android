package com.annieplayer.annie_music.kt.core.diagnostics

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.annieplayer.annie_music.kt.core.diagnostics.RuntimeLog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagnosticsExport {

    fun share(context: Context): String {
        val name = "annie-diag-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        val text = build(context)
        return runCatching {
            val dir = File(context.cacheDir, "diag")
            dir.mkdirs()
            val file = File(dir, name)
            file.writeText(text)
            val uri = FileProvider.getUriForFile(context, context.packageName + ".diagfiles", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "AnnieMusic 诊断 " + name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(send, "分享诊断").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            "已生成 " + name + "，选一个应用发送即可"
        }.getOrElse {
            runCatching {
                writeDownloads(context, name, text) ?: writeAppFiles(context, name, text)
            }.getOrElse { "分享失败：" + it::class.java.simpleName + (it.message?.let { m -> " " + m } ?: "") }
        }
    }

    private fun build(context: Context): String {
        val sb = StringBuilder()
        val now = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        sb.appendLine("AnnieMusic 诊断")
        sb.appendLine("导出时间 " + now)
        sb.appendLine(
            "设备 " + Build.MANUFACTURER + " " + Build.MODEL +
                " · Android " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")",
        )
        versionName(context)?.let { sb.appendLine("应用版本 " + it) }
        sb.appendLine()
        sb.appendLine("===== usbdac 库（直连是否真的开起来了） =====")
        sb.appendLine("库版本 " + runCatching { dev.usbdac.UsbDac.nativeVersion }.getOrElse { "不可用:" + it::class.java.simpleName })
        sb.appendLine("最近一次 " + com.annieplayer.annie_music.kt.core.audio.UsbdacNotes.lastOpenNote.ifBlank { "（无）" })
        sb.appendLine("最近失败 " + com.annieplayer.annie_music.kt.core.audio.UsbdacNotes.lastFailure.ifBlank { "（无）" })
        sb.appendLine("硬件音量 " + com.annieplayer.annie_music.kt.core.audio.UsbdacNotes.lastVolumeNote.ifBlank { "（无）" })
        val ev = com.annieplayer.annie_music.kt.core.audio.ExclusiveVolume.state.value
        sb.appendLine(
            "独占音量 available=${ev.available} raw=${ev.raw} hw=${ev.hardware != null}" +
                " db=${ev.db} eff=${ev.effectiveDb} hwv=${ev.hardware?.value}",
        )
        sb.appendLine()
        sb.appendLine("===== USB 描述符（只读，不 claim 接口） =====")
        sb.appendLine(usbDescriptorSection(context))
        sb.appendLine()
        sb.appendLine("===== USB 独占自动探测（按 vid:pid 持久化） =====")
        sb.appendLine(usbdacProbeSection(context))
        sb.appendLine()
        sb.appendLine("===== 运行日志（新 → 旧） =====")
        RuntimeLog.snapshot().forEach { sb.appendLine("[" + it.tag + "] " + it.message) }
        return sb.toString()
    }

    private fun usbDescriptorSection(context: Context): String {
        val devices = runCatching { dev.usbdac.UsbDac.attachedDacs(context) }.getOrDefault(emptyList())
        if (devices.isEmpty()) return "（当前没有 USB 音频设备）"
        val sb = StringBuilder()
        for (device in devices) {
            sb.appendLine(
                "设备 vid=0x" + Integer.toHexString(device.vendorId) +
                    " pid=0x" + Integer.toHexString(device.productId) +
                    " · " + device.deviceName + " · " + device.productName,
            )
            val granted = runCatching { dev.usbdac.UsbDac.hasPermission(context, device) }.getOrDefault(false)
            sb.appendLine(if (granted) "  已授权" else "  未授权（插上后先在应用内允许一次）")
            runCatching { device.configurations }.getOrNull()?.forEach { cfg ->
                sb.appendLine(
                    "  config id=" + cfg.id +
                        " playback=" + cfg.hasPlayback + " capture=" + cfg.hasCapture,
                )
            }
        }
        return sb.toString().trimEnd()
    }

    private fun usbdacProbeSection(context: Context): String {
        val prefs = runCatching {
            context.getSharedPreferences("usbdac-caps", Context.MODE_PRIVATE)
        }.getOrNull() ?: return "（读不到 usbdac-caps）"
        val rows = prefs.all.entries
            .filter { com.annieplayer.annie_music.kt.core.audio.UsbdacProbeCodec.isProbeKey(it.key) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                com.annieplayer.annie_music.kt.core.audio.UsbdacProbeCodec.decode(raw)
            }
            .sortedBy { it.key }
            .map { record ->
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                    .format(Date(record.probedAt))
                record.display + " (" + record.key + ") UAC" + record.uacVersion + " · 探测于 " + stamp +
                    "\n  pcm16 " + record.pcm16.sorted()
                        .joinToString(",") { com.annieplayer.annie_music.kt.core.audio.usbdacProbePcmLabel(it) }
                        .ifEmpty { "-" } +
                    "\n  pcm24 " + record.pcm24.sorted()
                        .joinToString(",") { com.annieplayer.annie_music.kt.core.audio.usbdacProbePcmLabel(it) }
                        .ifEmpty { "-" } +
                    "\n  native_dsd " + record.nativeBitRates.sorted()
                        .joinToString(",") { com.annieplayer.annie_music.kt.core.audio.usbdacProbeDsdLabel(it) }
                        .ifEmpty { "-" } + " settled=" + record.nativeSettled +
                    "\n  dop_open_ok " + record.dopOpenOk.sorted()
                        .joinToString(",") { com.annieplayer.annie_music.kt.core.audio.usbdacProbeDsdLabel(it) }
                        .ifEmpty { "-" } + " settled=" + record.dopSettled +
                    "\n  dop_heard " + if (record.dopHeardKnown) {
                        record.dopHeard.sorted()
                            .joinToString(",") {
                                com.annieplayer.annie_music.kt.core.audio.usbdacProbeDsdLabel(it)
                            }
                            .ifEmpty { "-" }
                    } else {
                        "unknown"
                    } +
                    "\n  原始串 " + com.annieplayer.annie_music.kt.core.audio.UsbdacProbeCodec.encode(record)
            }
        val file = File(context.filesDir, "usbdac-probe.txt")
        val last = if (file.exists()) {
            file.absolutePath + " · " + SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                .format(Date(file.lastModified()))
        } else {
            "（无）"
        }
        if (rows.isEmpty()) return "（还没探测过；插上 USB DAC 后会自动探一轮）\n最近一轮文件 " + last
        return rows.joinToString("\n") + "\n最近一轮文件 " + last
    }

    private fun versionName(context: Context): String? =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()

    private fun writeDownloads(context: Context, name: String, text: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: return null
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return "已导出到 下载/" + name
    }

    private fun writeAppFiles(context: Context, name: String, text: String): String {
        val file = File(context.filesDir, name)
        file.writeText(text)
        return "已导出到 " + file.absolutePath
    }
}
